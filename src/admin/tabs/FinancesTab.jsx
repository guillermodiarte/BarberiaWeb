import React, { useState, useEffect, useMemo } from 'react';
import {
  TrendingUp, TrendingDown, DollarSign, Scissors, Calendar, Filter,
  Search, Eye, Download, Pencil, Trash2, CheckCircle2, AlertCircle,
  CreditCard, Banknote, Building2, User, ChevronLeft, ChevronRight,
  Receipt, X, Loader2
} from 'lucide-react';
import { api } from '../../api';
import { Modal, ConfirmDialog } from '../../components/common/Modal';
import { MonthYearPicker } from '../components/MonthYearPicker';

const toYMD = (d) => {
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
};

const formatARS = (val) => `$${Math.round(val || 0).toLocaleString('es-AR')}`;

const getPeriodRange = (periodType, anchorDate) => {
  const d = new Date(anchorDate);
  d.setHours(0, 0, 0, 0);

  if (periodType === 'day') {
    const str = toYMD(d);
    return {
      from: str,
      to: str,
      label: d.toLocaleDateString('es-AR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }),
    };
  }

  if (periodType === 'week') {
    // Monday-based week
    const dayOfWeek = d.getDay();
    const diffToMonday = dayOfWeek === 0 ? -6 : 1 - dayOfWeek;
    const start = new Date(d);
    start.setDate(d.getDate() + diffToMonday);
    const end = new Date(start);
    end.setDate(start.getDate() + 6);
    return {
      from: toYMD(start),
      to: toYMD(end),
      label: `Semana del ${start.toLocaleDateString('es-AR', { day: 'numeric', month: 'short' })} al ${end.toLocaleDateString('es-AR', { day: 'numeric', month: 'short', year: 'numeric' })}`,
    };
  }

  if (periodType === 'month') {
    const start = new Date(d.getFullYear(), d.getMonth(), 1);
    const end = new Date(d.getFullYear(), d.getMonth() + 1, 0);
    return {
      from: toYMD(start),
      to: toYMD(end),
      label: start.toLocaleDateString('es-AR', { month: 'long', year: 'numeric' }),
    };
  }

  // year
  const start = new Date(d.getFullYear(), 0, 1);
  const end = new Date(d.getFullYear(), 11, 31);
  return {
    from: toYMD(start),
    to: toYMD(end),
    label: `Año ${d.getFullYear()}`,
  };
};

const shiftAnchorDate = (anchorDate, periodType, delta) => {
  const d = new Date(anchorDate);
  if (periodType === 'day') d.setDate(d.getDate() + delta);
  else if (periodType === 'week') d.setDate(d.getDate() + delta * 7);
  else if (periodType === 'month') d.setMonth(d.getMonth() + delta);
  else if (periodType === 'year') d.setFullYear(d.getFullYear() + delta);
  return d;
};

export const FinancesTab = ({ user }) => {
  const [periodType, setPeriodType] = useState('month'); // 'day' | 'week' | 'month' | 'year'
  const [anchorDate, setAnchorDate] = useState(() => new Date());
  const [selectedBarberFilter, setSelectedBarberFilter] = useState('');
  const [paymentFilter, setPaymentFilter] = useState('');
  const [searchQuery, setSearchQuery] = useState('');

  const [records, setRecords] = useState([]);
  const [productSales, setProductSales] = useState([]);
  const [expenses, setExpenses] = useState([]);
  const [services, setServices] = useState([]);
  const [barbers, setBarbers] = useState([]);
  const [customers, setCustomers] = useState([]);
  const [loading, setLoading] = useState(true);

  // Receipt viewer modal
  const [viewingReceiptUrl, setViewingReceiptUrl] = useState('');
  const [downloadingId, setDownloadingId] = useState(null);

  // Edit modal state
  const [editingRecord, setEditingRecord] = useState(null);
  const [editServiceId, setEditServiceId] = useState('');
  const [editBarberId, setEditBarberId] = useState('');
  const [editCustomerId, setEditCustomerId] = useState('');
  const [editPaymentOption, setEditPaymentOption] = useState('shop_transfer');
  const [editPriceOverride, setEditPriceOverride] = useState('');
  const [editNotes, setEditNotes] = useState('');
  const [editSubmitting, setEditSubmitting] = useState(false);
  const [editError, setEditError] = useState('');

  // Delete dialog state
  const [deleteId, setDeleteId] = useState(null);
  const [isResetModalOpen, setIsResetModalOpen] = useState(false);
  const [resettingFinance, setResettingFinance] = useState(false);
  const isSuperAdmin = user?.role === 'superadmin';

  const range = useMemo(() => getPeriodRange(periodType, anchorDate), [periodType, anchorDate]);

  const loadData = async () => {
    setLoading(true);
    try {
      const cutParams = {
        date_from: range.from,
        date_to: range.to,
        limit: 2000,
      };
      if (selectedBarberFilter) cutParams.barber_id = selectedBarberFilter;

      const [recs, sales, exps, srvs, brbs, custs] = await Promise.all([
        api.getServiceRecords(cutParams),
        api.getProductSales({ date_from: range.from, date_to: range.to, limit: 2000 }).catch(() => []),
        api.getExpenses({ date_from: range.from, date_to: range.to, limit: 1000 }).catch(() => []),
        api.getServices(true),
        api.getBarbers(true, true),
        api.getCustomers('').catch(() => []),
      ]);

      setRecords(recs || []);
      setProductSales(sales || []);
      setExpenses(exps || []);
      setServices(srvs || []);
      setBarbers(brbs || []);
      setCustomers(custs || []);
    } catch (err) {
      console.error('Error cargando finanzas:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [range.from, range.to, selectedBarberFilter]);

  const filteredRecords = useMemo(() => {
    return records.filter((r) => {
      if (paymentFilter && r.payment_method !== paymentFilter) return false;
      if (searchQuery.trim()) {
        const q = searchQuery.toLowerCase();
        const cust = (r.customer_name || '').toLowerCase();
        const phone = (r.customer_phone || '').toLowerCase();
        const barb = (r.barber_name || '').toLowerCase();
        const srv = (r.service_name || '').toLowerCase();
        if (!cust.includes(q) && !phone.includes(q) && !barb.includes(q) && !srv.includes(q)) {
          return false;
        }
      }
      return true;
    });
  }, [records, paymentFilter, searchQuery]);

  // Financial KPIs for Admin
  const financials = useMemo(() => {
    const cutsGross = records.reduce((acc, r) => acc + (r.price || 0), 0);
    const cutsBarberPay = records.reduce((acc, r) => acc + (r.barber_earnings || 0), 0);
    const cutsShopProfit = records.reduce((acc, r) => acc + (r.shop_earnings || 0), 0);

    const salesGross = productSales.reduce((acc, s) => acc + (s.total_amount || 0), 0);
    const salesBarberPay = productSales.reduce((acc, s) => acc + (s.barber_commission_amount || 0), 0);
    const salesShopProfit = productSales.reduce((acc, s) => acc + (s.shop_earnings || 0), 0);

    const totalExpenses = expenses.reduce((acc, e) => acc + (e.amount || 0), 0);
    const expensesByCategory = { services: 0, maintenance: 0, supplies: 0 };
    expenses.forEach((e) => {
      if (e.category === 'fixed' || e.category === 'services') expensesByCategory.services += e.amount || 0;
      else if (e.category === 'maintenance') expensesByCategory.maintenance += e.amount || 0;
      else expensesByCategory.supplies += e.amount || 0;
    });

    const totalGross = cutsGross + salesGross;
    const totalBarberPay = cutsBarberPay + salesBarberPay;
    const totalLossesAndCosts = totalBarberPay + totalExpenses;
    const adminNetProfit = cutsShopProfit + salesShopProfit - totalExpenses;

    const byPayment = {
      cash: 0,
      transfer_shop: 0,
      transfer_barber: 0,
      bonified: 0,
    };
    records.forEach((r) => {
      if (byPayment[r.payment_method] !== undefined) {
        byPayment[r.payment_method] += r.price || 0;
      }
    });

    return {
      cutsCount: records.length,
      cutsGross,
      salesGross,
      totalGross,
      totalBarberPay,
      totalExpenses,
      expensesByCategory,
      totalLossesAndCosts,
      adminNetProfit,
      byPayment,
    };
  }, [records, productSales, expenses]);

  // Chart buckets for Ganancias vs Pérdidas/Egresos
  const chartBuckets = useMemo(() => {
    const bucketsMap = new Map();

    const addBucket = (key, label) => {
      if (!bucketsMap.has(key)) {
        bucketsMap.set(key, { key, label, income: 0, losses: 0 });
      }
      return bucketsMap.get(key);
    };

    if (periodType === 'day') {
      // Group in 4-hour blocks
      const blocks = [
        { k: '00-08', l: '00-08h' },
        { k: '08-12', l: '08-12h' },
        { k: '12-16', l: '12-16h' },
        { k: '16-20', l: '16-20h' },
        { k: '20-24', l: '20-24h' },
      ];
      blocks.forEach((b) => addBucket(b.k, b.l));
      const getBlockKey = (dtStr) => {
        const h = new Date(dtStr).getHours();
        if (h < 8) return '00-08';
        if (h < 12) return '08-12';
        if (h < 16) return '12-16';
        if (h < 20) return '16-20';
        return '20-24';
      };
      records.forEach((r) => {
        const b = bucketsMap.get(getBlockKey(r.created_at));
        if (b) {
          b.income += r.shop_earnings || 0;
          b.losses += r.barber_earnings || 0;
        }
      });
      productSales.forEach((s) => {
        const b = bucketsMap.get(getBlockKey(s.created_at));
        if (b) {
          b.income += s.shop_earnings || 0;
          b.losses += s.barber_commission_amount || 0;
        }
      });
      expenses.forEach((e) => {
        const b = bucketsMap.get('12-16');
        if (b) b.losses += e.amount || 0;
      });
    } else if (periodType === 'week') {
      const start = new Date(range.from + 'T00:00:00');
      const dayNames = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];
      for (let i = 0; i < 7; i++) {
        const d = new Date(start);
        d.setDate(start.getDate() + i);
        addBucket(toYMD(d), `${dayNames[i]} ${d.getDate()}`);
      }
      records.forEach((r) => {
        const k = toYMD(new Date(r.created_at));
        const b = bucketsMap.get(k);
        if (b) {
          b.income += r.shop_earnings || 0;
          b.losses += r.barber_earnings || 0;
        }
      });
      productSales.forEach((s) => {
        const k = toYMD(new Date(s.created_at));
        const b = bucketsMap.get(k);
        if (b) {
          b.income += s.shop_earnings || 0;
          b.losses += s.barber_commission_amount || 0;
        }
      });
      expenses.forEach((e) => {
        const b = bucketsMap.get(e.expense_date);
        if (b) b.losses += e.amount || 0;
      });
    } else if (periodType === 'month') {
      // Group into weeks 1..5
      for (let w = 1; w <= 5; w++) {
        addBucket(`S${w}`, `Sem ${w}`);
      }
      const getWeekKey = (dayNum) => `S${Math.min(5, Math.ceil(dayNum / 7))}`;
      records.forEach((r) => {
        const b = bucketsMap.get(getWeekKey(new Date(r.created_at).getDate()));
        if (b) {
          b.income += r.shop_earnings || 0;
          b.losses += r.barber_earnings || 0;
        }
      });
      productSales.forEach((s) => {
        const b = bucketsMap.get(getWeekKey(new Date(s.created_at).getDate()));
        if (b) {
          b.income += s.shop_earnings || 0;
          b.losses += s.barber_commission_amount || 0;
        }
      });
      expenses.forEach((e) => {
        const dayNum = parseInt((e.expense_date || '').split('-')[2] || '1', 10);
        const b = bucketsMap.get(getWeekKey(dayNum));
        if (b) b.losses += e.amount || 0;
      });
    } else {
      // year: 12 months
      const months = ['Ene', 'Feb', 'Mar', 'Abr', 'May', 'Jun', 'Jul', 'Ago', 'Sep', 'Oct', 'Nov', 'Dic'];
      months.forEach((m, idx) => addBucket(String(idx), m));
      records.forEach((r) => {
        const b = bucketsMap.get(String(new Date(r.created_at).getMonth()));
        if (b) {
          b.income += r.shop_earnings || 0;
          b.losses += r.barber_earnings || 0;
        }
      });
      productSales.forEach((s) => {
        const b = bucketsMap.get(String(new Date(s.created_at).getMonth()));
        if (b) {
          b.income += s.shop_earnings || 0;
          b.losses += s.barber_commission_amount || 0;
        }
      });
      expenses.forEach((e) => {
        const mIdx = parseInt((e.expense_date || '').split('-')[1] || '1', 10) - 1;
        const b = bucketsMap.get(String(mIdx));
        if (b) b.losses += e.amount || 0;
      });
    }

    return Array.from(bucketsMap.values());
  }, [periodType, range.from, records, productSales, expenses]);

  const maxBucketValue = useMemo(() => {
    const vals = chartBuckets.flatMap((b) => [b.income, b.losses]);
    return Math.max(1, ...vals);
  }, [chartBuckets]);

  const handleDownloadReceipt = async (record) => {
    if (!record.receipt_url) return;
    setDownloadingId(record.id);
    try {
      const resp = await fetch(record.receipt_url);
      if (!resp.ok) throw new Error('No se pudo descargar el comprobante');
      const blob = await resp.blob();
      const url = window.URL.createObjectURL(blob);
      const ext = record.receipt_url.split('.').pop()?.split('?')[0] || 'jpg';
      const a = document.createElement('a');
      a.href = url;
      a.download = `comprobante_corte_${record.id}.${ext}`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.URL.revokeObjectURL(url);
    } catch (err) {
      alert(err.message || 'Error al descargar comprobante');
    } finally {
      setDownloadingId(null);
    }
  };

  const handleOpenEdit = (r) => {
    setEditingRecord(r);
    setEditServiceId(String(r.service_id));
    setEditBarberId(String(r.barber_id));
    setEditCustomerId(r.customer_id ? String(r.customer_id) : '');
    setEditPaymentOption(
      r.payment_method === 'cash'
        ? 'cash'
        : r.payment_method === 'transfer_barber'
          ? 'barber_transfer'
          : 'shop_transfer'
    );
    setEditPriceOverride(String(r.price));
    setEditNotes(r.notes || '');
    setEditError('');
  };

  const handleSaveEdit = async (e) => {
    e.preventDefault();
    if (!editingRecord) return;
    setEditSubmitting(true);
    setEditError('');
    try {
      let collectedBy = 'admin';
      let paymentMethod = 'transfer_shop';
      if (editPaymentOption === 'barber_transfer') {
        collectedBy = 'barber';
        paymentMethod = 'transfer_barber';
      } else if (editPaymentOption === 'cash') {
        collectedBy = 'admin';
        paymentMethod = 'cash';
      }

      await api.updateServiceRecord(editingRecord.id, {
        service_id: parseInt(editServiceId),
        barber_id: parseInt(editBarberId),
        customer_id: editCustomerId ? parseInt(editCustomerId) : null,
        price_override: editPriceOverride !== '' ? parseFloat(editPriceOverride) : null,
        collected_by: collectedBy,
        payment_method: paymentMethod,
        notes: editNotes || null,
      });
      setEditingRecord(null);
      loadData();
    } catch (err) {
      setEditError(err.message || 'Error al guardar cambios');
    } finally {
      setEditSubmitting(false);
    }
  };

  const handleDelete = async () => {
    if (!deleteId) return;
    try {
      await api.deleteServiceRecord(deleteId);
      setDeleteId(null);
      loadData();
    } catch (err) {
      alert(err.message || 'Error al eliminar el corte');
    }
  };

  const handleResetFinance = async () => {
    setResettingFinance(true);
    try {
      await api.resetAllFinanceData();
      setIsResetModalOpen(false);
      loadData();
    } catch (err) {
      alert(err.message || 'Error al reiniciar finanzas');
    } finally {
      setResettingFinance(false);
    }
  };

  const renderPaymentBadge = (r) => {
    if (r.payment_method === 'cash') {
      return (
        <span className="inline-flex items-center space-x-1 px-2 py-0.5 rounded-md bg-emerald-500/15 border border-emerald-500/30 text-emerald-300 text-[11px] font-bold">
          <Banknote className="w-3 h-3" />
          <span>Efectivo</span>
        </span>
      );
    }
    if (r.payment_method === 'transfer_shop') {
      return (
        <span className="inline-flex items-center space-x-1 px-2 py-0.5 rounded-md bg-cyan-500/15 border border-cyan-500/30 text-cyan-300 text-[11px] font-bold">
          <Building2 className="w-3 h-3" />
          <span>Transf. → Cuenta Barbería</span>
        </span>
      );
    }
    if (r.payment_method === 'transfer_barber') {
      return (
        <span className="inline-flex items-center space-x-1 px-2 py-0.5 rounded-md bg-amber-500/15 border border-amber-500/30 text-amber-300 text-[11px] font-bold">
          <User className="w-3 h-3" />
          <span>Transf. → Cuenta {r.barber_name || 'Barbero'}</span>
        </span>
      );
    }
    return (
      <span className="inline-flex items-center space-x-1 px-2 py-0.5 rounded-md bg-purple-500/15 border border-purple-500/30 text-purple-300 text-[11px] font-bold">
        <span>Bonificado (Canje)</span>
      </span>
    );
  };

  return (
    <div className="space-y-6">
      {/* Header & Period Switcher */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 bg-slate-900/90 border border-slate-800 rounded-2xl p-4 sm:p-5">
        <div>
          <h2 className="text-lg sm:text-xl font-extrabold text-white flex items-center space-x-2">
            <TrendingUp className="w-5 h-5 text-amber-400" />
            <span>Finanzas del Administrador</span>
          </h2>
          <p className="text-xs text-slate-400 mt-0.5 capitalize">{range.label}</p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {/* Period Tabs */}
          <div className="inline-flex bg-slate-950 p-1 rounded-xl border border-slate-800">
            {[
              { id: 'day', label: 'Día' },
              { id: 'week', label: 'Semana' },
              { id: 'month', label: 'Mes' },
              { id: 'year', label: 'Año' },
            ].map((p) => (
              <button
                key={p.id}
                type="button"
                onClick={() => setPeriodType(p.id)}
                className={`px-3 py-1.5 rounded-lg text-xs font-bold transition-all ${
                  periodType === p.id
                    ? 'bg-amber-500 text-slate-950 shadow'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                {p.label}
              </button>
            ))}
          </div>

          {/* Date Navigation */}
          <div className="inline-flex items-center bg-slate-950 border border-slate-800 rounded-xl p-1">
            <button
              type="button"
              onClick={() => setAnchorDate((d) => shiftAnchorDate(d, periodType, -1))}
              className="p-1.5 text-slate-400 hover:text-white rounded-lg"
              title="Período anterior"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            {periodType === 'month' ? (
              <MonthYearPicker
                value={`${anchorDate.getFullYear()}-${String(anchorDate.getMonth() + 1).padStart(2, '0')}`}
                onChange={(val) => {
                  const [y, m] = val.split('-').map(Number);
                  setAnchorDate(new Date(y, m - 1, 1));
                }}
              />
            ) : periodType === 'year' ? (
              <span className="px-3 py-1 text-xs font-bold text-amber-400">
                {anchorDate.getFullYear()}
              </span>
            ) : (
              <label className="relative inline-flex items-center space-x-1.5 px-2.5 py-1 text-xs font-bold text-amber-400 hover:text-amber-300 hover:bg-slate-800/80 rounded-lg cursor-pointer transition-colors">
                <Calendar className="w-3.5 h-3.5 shrink-0" />
                <span>
                  {anchorDate.toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: 'numeric' })}
                </span>
                <input
                  type="date"
                  value={toYMD(anchorDate)}
                  onChange={(e) => {
                    if (!e.target.value) return;
                    const [y, m, d] = e.target.value.split('-').map(Number);
                    setAnchorDate(new Date(y, m - 1, d));
                  }}
                  onClick={(e) => { try { e.target.showPicker(); } catch (_) {} }}
                  className="absolute inset-0 opacity-0 cursor-pointer [color-scheme:dark]"
                />
              </label>
            )}
            <button
              type="button"
              onClick={() => setAnchorDate((d) => shiftAnchorDate(d, periodType, 1))}
              className="p-1.5 text-slate-400 hover:text-white rounded-lg"
              title="Período siguiente"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>

          {isSuperAdmin && (
            <button
              type="button"
              onClick={() => setIsResetModalOpen(true)}
              className="px-3.5 py-2 bg-rose-500/15 hover:bg-rose-500/25 text-rose-300 border border-rose-500/40 rounded-xl text-xs font-extrabold flex items-center space-x-1.5 transition-colors"
              title="Eliminar todos los cortes, ventas, gastos y cierres de caja (Solo SuperAdmin)"
            >
              <Trash2 className="w-3.5 h-3.5" />
              <span>Reiniciar Finanzas ($0)</span>
            </button>
          )}
        </div>
      </div>

      {/* Financial KPIs */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-4">
          <div className="flex items-center justify-between text-xs text-slate-400">
            <span>Ingresos Brutos ({financials.cutsCount} cortes)</span>
            <DollarSign className="w-4 h-4 text-cyan-400" />
          </div>
          <div className="text-2xl font-extrabold text-white mt-2">{formatARS(financials.totalGross)}</div>
          <div className="text-[11px] text-slate-400 mt-1">
            Cortes: {formatARS(financials.cutsGross)} · Ventas: {formatARS(financials.salesGross)}
          </div>
        </div>

        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-4">
          <div className="flex items-center justify-between text-xs text-slate-400">
            <span>Comisiones Barberos</span>
            <Scissors className="w-4 h-4 text-amber-400" />
          </div>
          <div className="text-2xl font-extrabold text-amber-400 mt-2">{formatARS(financials.totalBarberPay)}</div>
          <div className="text-[11px] text-slate-400 mt-1">Correspondiente al staff en el período</div>
        </div>

        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-4">
          <div className="flex items-center justify-between text-xs text-slate-400">
            <span>Gastos / Pérdidas del Salón</span>
            <TrendingDown className="w-4 h-4 text-rose-400" />
          </div>
          <div className="text-2xl font-extrabold text-rose-400 mt-2">{formatARS(financials.totalExpenses)}</div>
          <div className="text-[11px] text-slate-400 mt-1">
            Serv: {formatARS(financials.expensesByCategory.services)} · Mant: {formatARS(financials.expensesByCategory.maintenance)} · Ins: {formatARS(financials.expensesByCategory.supplies)}
          </div>
        </div>

        <div
          className={`rounded-2xl p-4 border ${
            financials.adminNetProfit >= 0
              ? 'bg-emerald-500/10 border-emerald-500/40'
              : 'bg-rose-500/10 border-rose-500/40'
          }`}
        >
          <div className="flex items-center justify-between text-xs font-semibold text-slate-300">
            <span>{financials.adminNetProfit >= 0 ? 'Ganancia Neta (Admin)' : 'Pérdida Neta (Admin)'}</span>
            {financials.adminNetProfit >= 0 ? (
              <TrendingUp className="w-4 h-4 text-emerald-400" />
            ) : (
              <TrendingDown className="w-4 h-4 text-rose-400" />
            )}
          </div>
          <div
            className={`text-2xl font-extrabold mt-2 ${
              financials.adminNetProfit >= 0 ? 'text-emerald-400' : 'text-rose-400'
            }`}
          >
            {financials.adminNetProfit < 0 ? '-' : ''}
            {formatARS(Math.abs(financials.adminNetProfit))}
          </div>
          <div className="text-[11px] text-slate-300 mt-1">Ingresos Barbería menos gastos del salón</div>
        </div>
      </div>

      {/* Charts Row: Ganancias vs Pérdidas & Medios de Pago */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        {/* Bar Chart: Ganancias vs Pérdidas/Egresos */}
        <div className="lg:col-span-2 bg-slate-900 border border-slate-800 rounded-2xl p-5">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 mb-4">
            <div>
              <h3 className="text-sm font-bold text-white">Gráfico de Ganancias vs Pérdidas / Egresos</h3>
              <p className="text-[11px] text-slate-400">
                Comparativa entre ganancia de la barbería (verde) y comisiones + gastos (rojo)
              </p>
            </div>
            <div className="flex items-center space-x-4 text-[11px]">
              <span className="flex items-center space-x-1.5 text-emerald-400 font-semibold">
                <span className="w-2.5 h-2.5 rounded-sm bg-emerald-500 inline-block" />
                <span>Ganancia</span>
              </span>
              <span className="flex items-center space-x-1.5 text-rose-400 font-semibold">
                <span className="w-2.5 h-2.5 rounded-sm bg-rose-500 inline-block" />
                <span>Egresos / Pérdidas</span>
              </span>
            </div>
          </div>

          <div className="h-52 flex items-end gap-2 sm:gap-3 pt-4 border-b border-slate-800 pb-2 overflow-x-auto">
            {chartBuckets.map((b) => {
              const incH = Math.max(4, Math.round((b.income / maxBucketValue) * 160));
              const lossH = Math.max(4, Math.round((b.losses / maxBucketValue) * 160));
              return (
                <div key={b.key} className="flex-1 min-w-[38px] flex flex-col items-center group relative">
                  <div className="w-full flex items-end justify-center gap-1 h-44">
                    <div
                      style={{ height: `${b.income > 0 ? incH : 2}px` }}
                      className="w-3 sm:w-4 bg-emerald-500/90 hover:bg-emerald-400 rounded-t transition-all"
                      title={`${b.label} · Ganancia: ${formatARS(b.income)}`}
                    />
                    <div
                      style={{ height: `${b.losses > 0 ? lossH : 2}px` }}
                      className="w-3 sm:w-4 bg-rose-500/85 hover:bg-rose-400 rounded-t transition-all"
                      title={`${b.label} · Egresos: ${formatARS(b.losses)}`}
                    />
                  </div>
                  <span className="text-[10px] text-slate-400 mt-1.5 font-medium truncate max-w-full">
                    {b.label}
                  </span>
                </div>
              );
            })}
          </div>
        </div>

        {/* Payment Method Breakdown */}
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 flex flex-col justify-between">
          <div>
            <h3 className="text-sm font-bold text-white mb-1">Ingresos por Cuenta / Medio</h3>
            <p className="text-[11px] text-slate-400 mb-4">Distribución de los cortes del período</p>
            <div className="space-y-3">
              {[
                { label: 'Efectivo en Caja', val: financials.byPayment.cash, color: 'bg-emerald-500' },
                { label: 'Transferencia → Cuenta Barbería', val: financials.byPayment.transfer_shop, color: 'bg-cyan-500' },
                { label: 'Transferencia → Cuenta Barbero', val: financials.byPayment.transfer_barber, color: 'bg-amber-500' },
              ].map((row) => {
                const pct = financials.cutsGross > 0 ? Math.round((row.val / financials.cutsGross) * 100) : 0;
                return (
                  <div key={row.label} className="space-y-1">
                    <div className="flex items-center justify-between text-xs">
                      <span className="text-slate-300 font-medium">{row.label}</span>
                      <span className="text-white font-bold">{formatARS(row.val)} ({pct}%)</span>
                    </div>
                    <div className="w-full h-2 bg-slate-950 rounded-full overflow-hidden">
                      <div className={`h-full ${row.color} rounded-full`} style={{ width: `${pct}%` }} />
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          <div className="mt-4 pt-3 border-t border-slate-800 flex items-center justify-between text-xs">
            <span className="text-slate-400">Total Cortes:</span>
            <span className="text-amber-400 font-extrabold">{formatARS(financials.cutsGross)}</span>
          </div>
        </div>
      </div>

      {/* Filters for Cuts Table */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-4 flex flex-col md:flex-row gap-3 items-stretch md:items-center justify-between">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-slate-500 absolute left-3 top-3" />
          <input
            type="text"
            placeholder="Buscar por cliente, teléfono, barbero o servicio..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full bg-slate-950 border border-slate-800 rounded-xl pl-9 pr-3 py-2 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-amber-500"
          />
        </div>

        <div className="flex flex-wrap gap-2">
          <select
            value={selectedBarberFilter}
            onChange={(e) => setSelectedBarberFilter(e.target.value)}
            className="bg-slate-950 border border-slate-800 rounded-xl px-3 py-2 text-xs text-slate-200 focus:outline-none focus:border-amber-500"
          >
            <option value="">Todos los barberos</option>
            {barbers.map((b) => (
              <option key={b.id} value={b.id}>{b.full_name}</option>
            ))}
          </select>

          <select
            value={paymentFilter}
            onChange={(e) => setPaymentFilter(e.target.value)}
            className="bg-slate-950 border border-slate-800 rounded-xl px-3 py-2 text-xs text-slate-200 focus:outline-none focus:border-amber-500"
          >
            <option value="">Todos los pagos</option>
            <option value="cash">Efectivo</option>
            <option value="transfer_shop">Transf. Cuenta Barbería</option>
            <option value="transfer_barber">Transf. Cuenta Barbero</option>
            <option value="bonified">Bonificado</option>
          </select>
        </div>
      </div>

      {/* Detailed Cuts List */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl overflow-hidden">
        <div className="p-4 border-b border-slate-800 flex items-center justify-between">
          <h3 className="text-sm font-bold text-white">
            Detalle de Cortes Realizados ({filteredRecords.length})
          </h3>
        </div>

        {loading ? (
          <div className="p-10 flex items-center justify-center text-slate-400 text-xs">
            <Loader2 className="w-5 h-5 animate-spin text-amber-400 mr-2" />
            <span>Cargando movimientos financieros...</span>
          </div>
        ) : filteredRecords.length === 0 ? (
          <div className="p-10 text-center text-slate-400 text-xs">
            No se encontraron cortes para el período y filtros seleccionados.
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-950/70 text-slate-400 uppercase text-[10px] border-b border-slate-800">
                <tr>
                  <th className="px-4 py-3">Fecha</th>
                  <th className="px-4 py-3">Cliente</th>
                  <th className="px-4 py-3">Servicio</th>
                  <th className="px-4 py-3">Barbero</th>
                  <th className="px-4 py-3">Pago / Cuenta</th>
                  <th className="px-4 py-3 text-right">Monto</th>
                  <th className="px-4 py-3 text-center">Comprobante</th>
                  <th className="px-4 py-3 text-right">Acciones</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {filteredRecords.map((r) => {
                  const dt = new Date(r.created_at);
                  return (
                    <tr key={r.id} className="hover:bg-slate-800/40 transition-colors">
                      <td className="px-4 py-3 whitespace-nowrap text-slate-300">
                        <div className="font-semibold">{dt.toLocaleDateString('es-AR')}</div>
                        <div className="text-[10px] text-slate-500">
                          {dt.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' })}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <div className="font-bold text-white">{r.customer_name || 'Sin registrar'}</div>
                        {r.customer_phone && (
                          <div className="text-[10px] text-slate-400 font-mono">{r.customer_phone}</div>
                        )}
                      </td>
                      <td className="px-4 py-3 text-slate-200 font-medium">{r.service_name}</td>
                      <td className="px-4 py-3 text-cyan-300 font-semibold">{r.barber_name}</td>
                      <td className="px-4 py-3 whitespace-nowrap">{renderPaymentBadge(r)}</td>
                      <td className="px-4 py-3 text-right whitespace-nowrap">
                        <div className="font-extrabold text-white">{formatARS(r.price)}</div>
                        <div className="text-[10px] text-emerald-400">Casa: {formatARS(r.shop_earnings)}</div>
                      </td>
                      <td className="px-4 py-3 text-center whitespace-nowrap">
                        {r.receipt_url ? (
                          <div className="inline-flex items-center space-x-1">
                            <button
                              type="button"
                              onClick={() => setViewingReceiptUrl(r.receipt_url)}
                              className="p-1.5 bg-slate-800 hover:bg-slate-700 text-cyan-400 rounded-lg"
                              title="Ver comprobante"
                            >
                              <Eye className="w-3.5 h-3.5" />
                            </button>
                            <button
                              type="button"
                              disabled={downloadingId === r.id}
                              onClick={() => handleDownloadReceipt(r)}
                              className="p-1.5 bg-slate-800 hover:bg-slate-700 text-amber-400 rounded-lg disabled:opacity-50"
                              title="Descargar comprobante"
                            >
                              <Download className="w-3.5 h-3.5" />
                            </button>
                          </div>
                        ) : (
                          <span className="text-[10px] text-slate-600">—</span>
                        )}
                      </td>
                      <td className="px-4 py-3 text-right whitespace-nowrap">
                        <div className="inline-flex items-center space-x-1">
                          <button
                            type="button"
                            onClick={() => handleOpenEdit(r)}
                            className="p-1.5 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg"
                            title="Editar corte"
                          >
                            <Pencil className="w-3.5 h-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => setDeleteId(r.id)}
                            className="p-1.5 bg-rose-950/40 hover:bg-rose-900/60 text-rose-400 rounded-lg"
                            title="Eliminar corte"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Receipt Preview Modal */}
      {viewingReceiptUrl && (
        <Modal
          isOpen={true}
          onClose={() => setViewingReceiptUrl('')}
          title="Comprobante de Transferencia"
          maxWidth="max-w-lg"
        >
          <div className="space-y-4">
            <div className="bg-slate-950 rounded-xl border border-slate-800 p-2 flex items-center justify-center">
              <img
                src={viewingReceiptUrl}
                alt="Comprobante"
                className="max-h-[70vh] w-auto rounded-lg object-contain"
              />
            </div>
            <div className="flex justify-end space-x-2">
              <a
                href={viewingReceiptUrl}
                download
                target="_blank"
                rel="noreferrer"
                className="px-4 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 rounded-xl text-xs font-extrabold flex items-center space-x-1.5"
              >
                <Download className="w-3.5 h-3.5" />
                <span>Descargar</span>
              </a>
              <button
                type="button"
                onClick={() => setViewingReceiptUrl('')}
                className="px-4 py-2 bg-slate-800 text-slate-200 hover:text-white rounded-xl text-xs font-semibold"
              >
                Cerrar
              </button>
            </div>
          </div>
        </Modal>
      )}

      {/* Edit Cut Modal */}
      {editingRecord && (
        <Modal
          isOpen={true}
          onClose={() => setEditingRecord(null)}
          title={`Editar Corte #${editingRecord.id}`}
        >
          <form onSubmit={handleSaveEdit} className="space-y-4 text-xs">
            {editError && (
              <div className="p-3 bg-rose-500/15 border border-rose-500/40 text-rose-300 rounded-xl">
                {editError}
              </div>
            )}

            <div>
              <label className="block text-slate-400 font-bold mb-1">Servicio</label>
              <select
                value={editServiceId}
                onChange={(e) => setEditServiceId(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              >
                {services.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name} ({formatARS(s.price)})
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="block text-slate-400 font-bold mb-1">Barbero</label>
              <select
                value={editBarberId}
                onChange={(e) => setEditBarberId(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              >
                {barbers.map((b) => (
                  <option key={b.id} value={b.id}>
                    {b.full_name}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="block text-slate-400 font-bold mb-1">Cliente</label>
              <select
                value={editCustomerId}
                onChange={(e) => setEditCustomerId(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              >
                <option value="">Sin registrar</option>
                {customers.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.full_name} ({c.phone})
                  </option>
                ))}
              </select>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="block text-slate-400 font-bold mb-1">Medio de Pago / Cuenta</label>
                <select
                  value={editPaymentOption}
                  onChange={(e) => setEditPaymentOption(e.target.value)}
                  className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
                >
                  <option value="cash">Efectivo en Caja</option>
                  <option value="shop_transfer">Transferencia → Cuenta Barbería</option>
                  <option value="barber_transfer">Transferencia → Cuenta Barbero</option>
                </select>
              </div>
              <div>
                <label className="block text-slate-400 font-bold mb-1">Monto (ARS)</label>
                <input
                  type="number"
                  step="any"
                  value={editPriceOverride}
                  onChange={(e) => setEditPriceOverride(e.target.value)}
                  className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
                />
              </div>
            </div>

            <div>
              <label className="block text-slate-400 font-bold mb-1">Notas</label>
              <textarea
                rows={2}
                value={editNotes}
                onChange={(e) => setEditNotes(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              />
            </div>

            <div className="flex justify-end space-x-2 pt-2">
              <button
                type="button"
                onClick={() => setEditingRecord(null)}
                className="px-4 py-2 bg-slate-800 text-slate-300 rounded-xl"
              >
                Cancelar
              </button>
              <button
                type="submit"
                disabled={editSubmitting}
                className="px-5 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl disabled:opacity-50"
              >
                {editSubmitting ? 'Guardando...' : 'Guardar Cambios'}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {/* Delete Confirmation */}
      <ConfirmDialog
        isOpen={!!deleteId}
        onClose={() => setDeleteId(null)}
        onConfirm={handleDelete}
        title="Eliminar Registro de Corte"
        message="¿Estás seguro de eliminar este corte? Si otorgó puntos de fidelización al cliente, serán revertidos."
        isDanger={true}
        confirmText="Sí, Eliminar"
      />

      {/* SuperAdmin Reset All Finance Confirmation */}
      <ConfirmDialog
        isOpen={isResetModalOpen}
        onClose={() => !resettingFinance && setIsResetModalOpen(false)}
        onConfirm={handleResetFinance}
        loading={resettingFinance}
        title="Reiniciar Todas las Finanzas a $0"
        message="ATENCIÓN: Como SuperAdmin, esta acción eliminará PERMANENTEMENTE todos los cortes realizados, ventas de productos, gastos del salón y cierres de caja históricos para dejar el panel en $0. Los clientes, barberos, servicios e inventario se conservan intactos."
        isDanger={true}
        confirmText="Sí, Eliminar Todo y Dejar en $0"
      />
    </div>
  );
};
