import React, { useState, useEffect, useMemo } from 'react';
import {
  Plus, Trash2, ChevronLeft, ChevronRight, Zap, Wrench, Package, TrendingDown
} from 'lucide-react';
import { api } from '../../api';
import { Modal, ConfirmDialog } from '../../components/common/Modal';

const getCurrentMonthStr = () => {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  return `${y}-${m}`;
};

const shiftMonthStr = (monthStr, delta) => {
  const [y, m] = monthStr.split('-').map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
};

const formatMonthLabel = (monthStr) => {
  const [y, m] = monthStr.split('-').map(Number);
  const d = new Date(y, m - 1, 1);
  return d.toLocaleDateString('es-AR', { month: 'long', year: 'numeric' });
};

const normalizeCategory = (cat) => {
  if (cat === 'fixed' || cat === 'services') return 'services';
  if (cat === 'maintenance') return 'maintenance';
  return 'supplies'; // 'supplies' | 'variable'
};

const CATEGORY_META = {
  services: {
    label: 'Servicios',
    badgeClass: 'bg-cyan-500/10 text-cyan-300 border border-cyan-500/30',
    hint: 'Alquiler, luz, agua, internet, impuestos',
    icon: Zap,
    colorClass: 'text-cyan-400',
  },
  maintenance: {
    label: 'Mantenimiento',
    badgeClass: 'bg-purple-500/10 text-purple-300 border border-purple-500/30',
    hint: 'Reparaciones, equipos, pintura, limpieza',
    icon: Wrench,
    colorClass: 'text-purple-400',
  },
  supplies: {
    label: 'Insumos',
    badgeClass: 'bg-amber-500/10 text-amber-300 border border-amber-500/30',
    hint: 'Ceras, shampoos, navajas, descartables',
    icon: Package,
    colorClass: 'text-amber-400',
  },
};

export const ExpensesTab = () => {
  const [expenses, setExpenses] = useState([]);
  const [loading, setLoading] = useState(true);
  const [selectedMonth, setSelectedMonth] = useState(getCurrentMonthStr);
  const [categoryFilter, setCategoryFilter] = useState('');

  // Create Modal
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [title, setTitle] = useState('');
  const [category, setCategory] = useState('services');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [expenseDate, setExpenseDate] = useState(new Date().toISOString().split('T')[0]);
  const [modalError, setModalError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // Delete
  const [deleteId, setDeleteId] = useState(null);

  const loadExpenses = async () => {
    setLoading(true);
    try {
      const data = await api.getExpenses({ month: selectedMonth, limit: 500 });
      setExpenses(data || []);
    } catch (err) {
      console.error('Error cargando gastos:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadExpenses();
  }, [selectedMonth]);

  const handleOpenCreateModal = () => {
    setModalError('');
    const currentMonth = getCurrentMonthStr();
    if (selectedMonth === currentMonth) {
      setExpenseDate(new Date().toISOString().split('T')[0]);
    } else {
      setExpenseDate(`${selectedMonth}-01`);
    }
    setIsModalOpen(true);
  };

  const handleCreateExpense = async (e) => {
    e.preventDefault();
    if (!title || !amount || !expenseDate) {
      setModalError('Título, monto y fecha son obligatorios');
      return;
    }

    setSubmitting(true);
    setModalError('');
    try {
      await api.createExpense({
        title,
        category,
        amount: parseFloat(amount),
        description: description || null,
        expense_date: expenseDate,
      });
      setIsModalOpen(false);
      setTitle('');
      setAmount('');
      setDescription('');
      const createdMonth = expenseDate.slice(0, 7);
      if (createdMonth !== selectedMonth) {
        setSelectedMonth(createdMonth);
      } else {
        loadExpenses();
      }
    } catch (err) {
      setModalError(err.message || 'Error al registrar gasto');
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async () => {
    if (!deleteId) return;
    try {
      await api.deleteExpense(deleteId);
      setDeleteId(null);
      loadExpenses();
    } catch (err) {
      alert(err.message || 'Error al eliminar gasto');
    }
  };

  const totals = useMemo(() => {
    let services = 0;
    let maintenance = 0;
    let supplies = 0;
    expenses.forEach((e) => {
      const norm = normalizeCategory(e.category);
      if (norm === 'services') services += e.amount || 0;
      else if (norm === 'maintenance') maintenance += e.amount || 0;
      else supplies += e.amount || 0;
    });
    return {
      services,
      maintenance,
      supplies,
      total: services + maintenance + supplies,
    };
  }, [expenses]);

  const visibleExpenses = useMemo(() => {
    if (!categoryFilter) return expenses;
    return expenses.filter((e) => normalizeCategory(e.category) === categoryFilter);
  }, [expenses, categoryFilter]);

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col lg:flex-row items-start lg:items-center justify-between gap-4">
        <div>
          <h2 className="text-2xl font-bold text-white font-heading">
            Registro de Gastos y Egresos del Salón
          </h2>
          <p className="text-xs text-slate-400 mt-0.5">
            Organiza mensualmente servicios, mantenimiento e insumos; se descuentan como pérdidas en Finanzas.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3 w-full lg:w-auto justify-between lg:justify-end">
          {/* Selector de Mes */}
          <div className="flex items-center bg-slate-900 border border-slate-800 rounded-xl p-1 gap-1">
            <button
              type="button"
              onClick={() => setSelectedMonth((m) => shiftMonthStr(m, -1))}
              className="p-2 text-slate-400 hover:text-white hover:bg-slate-800 rounded-lg transition-colors"
              title="Mes anterior"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            <input
              type="month"
              value={selectedMonth}
              onChange={(e) => e.target.value && setSelectedMonth(e.target.value)}
              className="bg-transparent text-white text-xs font-bold px-2 py-1 focus:outline-none [color-scheme:dark] cursor-pointer"
            />
            <button
              type="button"
              onClick={() => setSelectedMonth((m) => shiftMonthStr(m, 1))}
              className="p-2 text-slate-400 hover:text-white hover:bg-slate-800 rounded-lg transition-colors"
              title="Mes siguiente"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>

          <button
            onClick={handleOpenCreateModal}
            className="px-5 py-2.5 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl text-xs transition-all shadow-lg shadow-amber-500/20 flex items-center space-x-2"
          >
            <Plus className="w-4 h-4 text-slate-950" />
            <span>Registrar Nuevo Gasto</span>
          </button>
        </div>
      </div>

      {/* Summary Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {['services', 'maintenance', 'supplies'].map((key) => {
          const meta = CATEGORY_META[key];
          const IconComp = meta.icon;
          const val = totals[key];
          const isSelected = categoryFilter === key;
          return (
            <button
              key={key}
              type="button"
              onClick={() => setCategoryFilter(isSelected ? '' : key)}
              className={`text-left bg-slate-900 border p-4 rounded-2xl transition-all ${
                isSelected
                  ? 'border-amber-500 ring-1 ring-amber-500/40'
                  : 'border-slate-800 hover:border-slate-700'
              }`}
            >
              <div className="flex items-center justify-between">
                <span className="text-[10px] text-slate-400 uppercase font-bold tracking-wider">
                  {meta.label}
                </span>
                <IconComp className={`w-4 h-4 ${meta.colorClass}`} />
              </div>
              <div className={`text-xl font-extrabold font-heading mt-1 ${meta.colorClass}`}>
                ${val.toLocaleString('es-AR')} <span className="text-xs font-normal text-slate-400">ARS</span>
              </div>
              <span className="text-[10px] text-slate-500 block truncate">{meta.hint}</span>
            </button>
          );
        })}

        <div className="bg-slate-900 border border-slate-800 p-4 rounded-2xl">
          <div className="flex items-center justify-between">
            <span className="text-[10px] text-slate-400 uppercase font-bold tracking-wider">
              Total Egresos ({formatMonthLabel(selectedMonth)})
            </span>
            <TrendingDown className="w-4 h-4 text-rose-400" />
          </div>
          <div className="text-xl font-extrabold text-rose-400 font-heading mt-1">
            ${totals.total.toLocaleString('es-AR')} <span className="text-xs font-normal text-slate-400">ARS</span>
          </div>
          <span className="text-[10px] text-slate-500">Se computa como pérdida en Finanzas</span>
        </div>
      </div>

      {/* Category Filter Tabs */}
      <div className="flex flex-wrap items-center gap-2">
        {[
          { key: '', label: `Todas (${expenses.length})` },
          { key: 'services', label: 'Servicios' },
          { key: 'maintenance', label: 'Mantenimiento' },
          { key: 'supplies', label: 'Insumos' },
        ].map((tab) => (
          <button
            key={tab.key || 'all'}
            type="button"
            onClick={() => setCategoryFilter(tab.key)}
            className={`px-3.5 py-1.5 rounded-xl text-xs font-bold transition-all ${
              categoryFilter === tab.key
                ? 'bg-amber-500 text-slate-950'
                : 'bg-slate-900 text-slate-400 border border-slate-800 hover:text-white'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {/* Expenses Table */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl overflow-hidden shadow-xl">
        <div
          className="hidden md:grid bg-slate-950 border-b border-slate-800 text-[11px] uppercase tracking-wider text-slate-400 font-semibold px-4 py-3"
          style={{ gridTemplateColumns: '100px 1.5fr 130px 120px 1fr 36px' }}
        >
          <div>Fecha</div>
          <div>Concepto</div>
          <div>Categoría</div>
          <div>Monto (ARS)</div>
          <div>Descripción</div>
          <div></div>
        </div>

        <div className="divide-y divide-slate-800/50">
          {loading ? (
            <div className="text-center py-12 text-slate-500 text-sm">Cargando gastos...</div>
          ) : visibleExpenses.length === 0 ? (
            <div className="text-center py-12 text-slate-500 text-sm">
              No hay gastos registrados en {formatMonthLabel(selectedMonth)} para esta categoría.
            </div>
          ) : (
            visibleExpenses.map((e) => {
              const norm = normalizeCategory(e.category);
              const meta = CATEGORY_META[norm];
              return (
                <div key={e.id} className="hover:bg-slate-800/30 transition-colors px-4 py-3">
                  {/* Mobile layout */}
                  <div className="flex flex-col gap-1.5 md:hidden text-xs">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <span className="font-bold text-white text-sm block">{e.title}</span>
                        <span className="text-[11px] text-slate-400">{e.expense_date}</span>
                      </div>
                      <span className="font-extrabold text-rose-400 text-sm whitespace-nowrap">
                        -${e.amount.toLocaleString('es-AR')}
                      </span>
                    </div>
                    <div className="flex items-center justify-between gap-2 pt-1 border-t border-slate-800/60">
                      <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase tracking-wider ${meta.badgeClass}`}>
                        {meta.label}
                      </span>
                      {e.description && (
                        <span className="text-[11px] text-slate-400 truncate max-w-[180px]">{e.description}</span>
                      )}
                      <button
                        onClick={() => setDeleteId(e.id)}
                        className="p-1 text-slate-400 hover:text-rose-400 rounded-lg ml-auto"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>

                  {/* Desktop layout */}
                  <div
                    className="hidden md:grid items-center gap-3 text-xs"
                    style={{ gridTemplateColumns: '100px 1.5fr 130px 120px 1fr 36px' }}
                  >
                    <div className="font-mono text-slate-300">{e.expense_date}</div>
                    <div className="font-bold text-white text-sm truncate">{e.title}</div>
                    <div>
                      <span className={`inline-block px-2 py-0.5 rounded-full text-[10px] font-bold uppercase tracking-wider ${meta.badgeClass}`}>
                        {meta.label}
                      </span>
                    </div>
                    <div className="font-extrabold text-rose-400 text-sm whitespace-nowrap">
                      -${e.amount.toLocaleString('es-AR')}
                    </div>
                    <div className="text-slate-400 truncate text-[11px]">{e.description || '—'}</div>
                    <div className="flex justify-end">
                      <button
                        onClick={() => setDeleteId(e.id)}
                        className="p-1.5 text-slate-400 hover:text-rose-400 hover:bg-slate-800 rounded-lg transition-colors"
                        title="Eliminar gasto"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                </div>
              );
            })
          )}
        </div>
      </div>

      {/* Modal: Registrar Gasto */}
      <Modal
        isOpen={isModalOpen}
        onClose={() => setIsModalOpen(false)}
        title="Registrar Nuevo Gasto Operativo"
        maxWidth="max-w-md"
      >
        <form onSubmit={handleCreateExpense} className="space-y-4 text-xs">
          {modalError && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 text-rose-400 rounded-xl">
              {modalError}
            </div>
          )}

          <div>
            <label className="block font-bold text-slate-300 mb-1">Concepto del Gasto *</label>
            <input
              type="text"
              required
              placeholder="Ej. Alquiler, Edenor, Compra de ceras, Arreglo sillón"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              className="w-full bg-slate-950 border border-slate-700 rounded-xl p-3 text-white"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-bold text-slate-300 mb-1">Categoría *</label>
              <select
                value={category}
                onChange={(e) => setCategory(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              >
                <option value="services">Servicios (Alquiler, Luz, Internet)</option>
                <option value="maintenance">Mantenimiento (Reparaciones, Limpieza)</option>
                <option value="supplies">Insumos (Ceras, Navajas, Descartables)</option>
              </select>
            </div>

            <div>
              <label className="block font-bold text-slate-300 mb-1">Monto (ARS) *</label>
              <input
                type="number"
                required
                placeholder="45000"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-rose-400 font-bold"
              />
            </div>
          </div>

          <div>
            <label className="block font-bold text-slate-300 mb-1">Fecha del Gasto *</label>
            <input
              type="date"
              required
              value={expenseDate}
              onClick={(e) => {
                try { e.target.showPicker(); } catch (_) {}
              }}
              onFocus={(e) => {
                try { e.target.showPicker(); } catch (_) {}
              }}
              onChange={(e) => setExpenseDate(e.target.value)}
              className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white cursor-pointer [color-scheme:dark]"
            />
          </div>

          <div>
            <label className="block font-bold text-slate-300 mb-1">Descripción / Observación</label>
            <textarea
              rows={2}
              placeholder="Número de factura o detalles..."
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
            />
          </div>

          <div className="flex justify-end space-x-2 pt-2">
            <button
              type="button"
              onClick={() => setIsModalOpen(false)}
              className="px-4 py-2 bg-slate-800 text-slate-300 rounded-xl"
            >
              Cancelar
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-5 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-bold rounded-xl"
            >
              {submitting ? 'Guardando...' : 'Registrar Gasto'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Delete confirmation */}
      <ConfirmDialog
        isOpen={!!deleteId}
        onClose={() => setDeleteId(null)}
        onConfirm={handleDelete}
        title="Eliminar Gasto"
        message="¿Estás seguro de que deseas eliminar este gasto registrado?"
        isDanger={true}
        confirmText="Sí, Eliminar"
      />
    </div>
  );
};
