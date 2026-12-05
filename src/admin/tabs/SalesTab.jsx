import React, { useState, useEffect } from 'react';
import {
  ShoppingBag, Plus, Trash2, CheckCircle2, FileText, Share2,
  User, Gift, Search, X
} from 'lucide-react';
import { api } from '../../api';
import { Modal, ConfirmDialog } from '../../components/common/Modal';

const normalizePhoneForWa = (phone) => {
  if (!phone || phone === 'S/T') return '';
  const digits = phone.replace(/\D/g, '');
  if (!digits) return '';
  return digits.startsWith('54') ? digits : `549${digits}`;
};

export const SalesTab = ({ user }) => {
  const [sales, setSales] = useState([]);
  const [products, setProducts] = useState([]);
  const [barbers, setBarbers] = useState([]);
  const [customers, setCustomers] = useState([]);
  const [settings, setSettings] = useState({});
  const [loading, setLoading] = useState(true);

  // New Sale Modal
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [productId, setProductId] = useState('');
  const [quantity, setQuantity] = useState(1);
  const [barberId, setBarberId] = useState('');
  const [collectedBy, setCollectedBy] = useState('barber');
  const [paymentMethod, setPaymentMethod] = useState('cash');
  const [notes, setNotes] = useState('');
  const [modalError, setModalError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // Customer selection / creation
  const [customerSearch, setCustomerSearch] = useState('');
  const [selectedCustomer, setSelectedCustomer] = useState(null);
  const [newCustomerName, setNewCustomerName] = useState('');
  const [newCustomerPhone, setNewCustomerPhone] = useState('');
  const [redeemPointsDiscount, setRedeemPointsDiscount] = useState(false);

  // Post-sale invoice modal
  const [createdSale, setCreatedSale] = useState(null);

  // Delete
  const [deleteId, setDeleteId] = useState(null);

  const isAdmin = user?.role === 'admin' || user?.role === 'superadmin';
  const isLoyaltyEnabled = settings.loyalty_program_enabled !== 'false';
  const isRedemptionEnabled = isLoyaltyEnabled && settings.product_points_redemption_enabled === 'true';
  const pointsRequired = parseInt(settings.points_for_product_discount || '50', 10) || 50;
  const commType = (settings.product_commission_type || 'percentage').toLowerCase();
  const commValue = parseFloat(settings.product_commission_value || '10') || 0;

  const loadData = async () => {
    setLoading(true);
    try {
      const [salesRes, prodRes, barbRes, custRes, pubSet] = await Promise.all([
        api.getProductSales(),
        api.getInventory({ category: 'resale' }),
        api.getBarbers(false),
        api.getCustomers().catch(() => []),
        api.getPublicSettings().catch(() => ({}))
      ]);
      setSales(salesRes || []);
      setProducts(prodRes || []);
      setBarbers(barbRes || []);
      setCustomers(custRes || []);
      setSettings(pubSet || {});

      if (prodRes && prodRes.length > 0 && !productId) {
        setProductId(String(prodRes[0].id));
      }
      if (!barberId) {
        if (!isAdmin) {
          setBarberId(String(user.id));
        } else if (barbRes && barbRes.length > 0) {
          setBarberId(String(barbRes[0].id));
        }
      }
    } catch (err) {
      console.error('Error cargando ventas:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const handleOpenCreate = () => {
    setModalError('');
    if (!isAdmin) {
      setBarberId(String(user.id));
      setCollectedBy('barber');
    } else {
      setCollectedBy('admin');
    }
    setQuantity(1);
    setCustomerSearch('');
    setSelectedCustomer(null);
    setNewCustomerName('');
    setNewCustomerPhone('');
    setRedeemPointsDiscount(false);
    setNotes('');
    setIsModalOpen(true);
  };

  const handleCreateSale = async (e) => {
    e.preventDefault();
    if (!productId) {
      setModalError('Selecciona el producto a vender');
      return;
    }

    setSubmitting(true);
    setModalError('');
    try {
      const payload = {
        product_id: parseInt(productId),
        quantity: parseInt(quantity) || 1,
        barber_id: barberId ? parseInt(barberId) : null,
        customer_id: selectedCustomer ? selectedCustomer.id : null,
        customer_name: !selectedCustomer && newCustomerName.trim() ? newCustomerName.trim() : null,
        customer_phone: !selectedCustomer && newCustomerPhone.trim() ? newCustomerPhone.trim() : null,
        collected_by: collectedBy,
        payment_method: paymentMethod,
        redeem_points_discount: redeemPointsDiscount,
        notes: notes || null
      };

      const res = await api.createProductSale(payload);
      setIsModalOpen(false);
      setCreatedSale(res);
      loadData();
    } catch (err) {
      setModalError(err.message || 'Error al registrar venta');
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async () => {
    if (!deleteId) return;
    try {
      await api.deleteProductSale(deleteId);
      setDeleteId(null);
      loadData();
    } catch (err) {
      alert(err.message || 'Error al anular venta');
    }
  };

  const handleSendWhatsApp = async (sale) => {
    try {
      await api.downloadSaleInvoicePdf(sale.id);
    } catch (e) {
      console.error(e);
    }
    const shopName = settings.barbershop_name || 'BarberShop Elite';
    const msg = `Hola${sale.customer_name ? ` ${sale.customer_name}` : ''}! Te compartimos el comprobante de tu compra en ${shopName}:\n• Producto: ${sale.product_name} x${sale.quantity}\n• Total: $${sale.total_amount.toLocaleString('es-AR')} ARS\n(Adjuntamos tu factura PDF #${String(sale.id).padStart(5, '0')})`;
    const waPhone = normalizePhoneForWa(sale.customer_phone);
    const url = waPhone
      ? `https://wa.me/${waPhone}?text=${encodeURIComponent(msg)}`
      : `https://wa.me/?text=${encodeURIComponent(msg)}`;
    window.open(url, '_blank');
  };

  const selectedProd = products.find(p => String(p.id) === String(productId));
  const canUsePointsDiscount =
    isRedemptionEnabled &&
    selectedProd &&
    selectedProd.discount_price != null &&
    selectedCustomer &&
    selectedCustomer.loyalty_points >= pointsRequired;

  useEffect(() => {
    if (!canUsePointsDiscount && redeemPointsDiscount) {
      setRedeemPointsDiscount(false);
    }
  }, [canUsePointsDiscount, redeemPointsDiscount]);

  const effectiveUnitPrice = selectedProd
    ? (redeemPointsDiscount && selectedProd.discount_price != null ? selectedProd.discount_price : selectedProd.sale_price)
    : 0;
  const totalAmount = effectiveUnitPrice * quantity;

  const selectedBarberObj = barbers.find(b => String(b.id) === String(barberId));
  const barberGetsComm = selectedBarberObj && selectedBarberObj.role === 'barber';
  const barberCommAmount = barberGetsComm
    ? (commType === 'fixed' ? Math.min(totalAmount, commValue) : totalAmount * (commValue / 100))
    : 0;
  const shopEarnings = totalAmount - barberCommAmount;

  const filteredCustomers = customerSearch.trim().length >= 1 && !selectedCustomer
    ? customers.filter(c =>
        c.full_name.toLowerCase().includes(customerSearch.toLowerCase()) ||
        (c.phone && c.phone.includes(customerSearch))
      ).slice(0, 5)
    : [];

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-2xl font-bold text-white font-heading">
            Ventas de Productos de Reventa
          </h2>
          <p className="text-xs text-slate-400 mt-0.5">
            Ventas asociadas a clientes, canje de puntos, comisión automática y factura PDF por WhatsApp.
          </p>
        </div>

        <button
          onClick={handleOpenCreate}
          className="px-5 py-2.5 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl text-xs transition-all shadow-lg shadow-amber-500/20 flex items-center space-x-2"
        >
          <Plus className="w-4 h-4 text-slate-950" />
          <span>Registrar Venta de Producto</span>
        </button>
      </div>

      {/* Sales Table */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl overflow-hidden shadow-xl">
        <div className="hidden md:grid bg-slate-950 border-b border-slate-800 text-[11px] uppercase tracking-wider text-slate-400 font-semibold px-4 py-3"
          style={{ gridTemplateColumns: '100px 1.5fr 1fr 1fr 1fr 120px' }}>
          <div>Fecha</div>
          <div>Producto</div>
          <div>Vendedor / Cliente</div>
          <div>Cobro / Canal</div>
          <div>Comisión / Barbería</div>
          <div className="text-right">Factura / Acc.</div>
        </div>

        <div className="divide-y divide-slate-800/50">
          {sales.length === 0 ? (
            <div className="text-center py-12 text-slate-500 text-sm">
              No hay ventas registradas aún.
            </div>
          ) : (
            sales.map((s) => {
              const dateObj = new Date(s.created_at);
              const dateStr = dateObj.toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit' });
              const timeStr = dateObj.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });

              return (
                <div key={s.id} className="hover:bg-slate-800/30 transition-colors px-4 py-3">
                  {/* Mobile layout */}
                  <div className="flex flex-col gap-1.5 md:hidden text-xs">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <div className="flex items-center space-x-1.5 flex-wrap">
                          <span className="font-bold text-white text-sm">{s.product_name}</span>
                          <span className="px-1.5 py-0.5 bg-amber-500/20 text-amber-300 rounded font-bold text-[10px]">x{s.quantity}</span>
                          {s.used_points_discount && (
                            <span className="px-1.5 py-0.5 bg-emerald-500/20 text-emerald-400 rounded font-bold text-[10px]">CANJE PTS</span>
                          )}
                        </div>
                        <span className="text-slate-400 text-[11px]">Vendido por: <strong className="text-slate-300">{s.barber_name}</strong></span>
                        {s.customer_name && (
                          <span className="text-cyan-400 text-[10px] block">
                            Cli: {s.customer_name}{s.customer_phone && s.customer_phone !== 'S/T' ? ` (${s.customer_phone})` : ''}
                          </span>
                        )}
                      </div>
                      <div className="text-right">
                        <span className="text-[10px] text-slate-400 font-mono block">{dateStr} {timeStr}</span>
                        <span className="font-extrabold text-white text-sm">${s.total_amount.toLocaleString('es-AR')}</span>
                      </div>
                    </div>
                    <div className="flex items-center gap-2 flex-wrap text-[11px] pt-1.5 border-t border-slate-800/60">
                      <span className="text-emerald-400 font-semibold">Com: ${s.barber_commission_amount.toLocaleString('es-AR')}</span>
                      <span className="text-slate-500">·</span>
                      <span className="text-amber-300 font-semibold">Casa: ${s.shop_earnings.toLocaleString('es-AR')}</span>
                      <div className="ml-auto flex items-center space-x-1.5">
                        <button
                          onClick={() => api.downloadSaleInvoicePdf(s.id)}
                          className="px-2 py-1 bg-slate-800 text-slate-200 rounded-lg text-[10px] font-bold flex items-center space-x-1"
                        >
                          <FileText className="w-3 h-3 text-amber-400" />
                          <span>PDF</span>
                        </button>
                        <button
                          onClick={() => handleSendWhatsApp(s)}
                          className="px-2 py-1 bg-emerald-500/15 text-emerald-400 border border-emerald-500/30 rounded-lg text-[10px] font-bold flex items-center space-x-1"
                        >
                          <Share2 className="w-3 h-3" />
                          <span>WhatsApp</span>
                        </button>
                        {isAdmin && !s.is_settled && (
                          <button onClick={() => setDeleteId(s.id)} className="p-1 text-slate-400 hover:text-rose-400 rounded-lg">
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        )}
                      </div>
                    </div>
                  </div>

                  {/* Desktop layout */}
                  <div className="hidden md:grid items-center gap-3 text-xs"
                    style={{ gridTemplateColumns: '100px 1.5fr 1fr 1fr 1fr 120px' }}>
                    <div className="font-mono text-slate-400">
                      <span className="text-white font-semibold">{dateStr}</span>
                      <span className="block text-[11px] text-slate-500">{timeStr}</span>
                    </div>

                    <div className="min-w-0">
                      <div className="flex items-center space-x-1.5 flex-wrap">
                        <span className="font-bold text-white truncate">{s.product_name}</span>
                        <span className="px-1.5 py-0.5 bg-amber-500/20 text-amber-300 rounded font-bold text-[10px] shrink-0">x{s.quantity}</span>
                        {s.used_points_discount && (
                          <span className="px-1.5 py-0.5 bg-emerald-500/20 text-emerald-400 rounded font-bold text-[9px] shrink-0">DESCUENTO PTS</span>
                        )}
                      </div>
                    </div>

                    <div className="min-w-0">
                      <span className="font-semibold text-slate-200 block truncate">{s.barber_name}</span>
                      {s.customer_name && (
                        <span className="text-[11px] text-cyan-400 block truncate">
                          {s.customer_name}{s.customer_phone && s.customer_phone !== 'S/T' ? ` · ${s.customer_phone}` : ''}
                        </span>
                      )}
                    </div>

                    <div>
                      <span className="font-extrabold text-white text-sm block">${s.total_amount.toLocaleString('es-AR')}</span>
                      <span className="text-[11px] text-slate-400 block">
                        {s.collected_by === 'barber' ? '💈 Barbero' : '🏢 La Casa'} · {s.payment_method === 'cash' ? 'Efectivo' : 'Transf.'}
                      </span>
                    </div>

                    <div>
                      <span className="font-bold text-emerald-400 block">
                        {s.barber_commission_amount > 0 ? `Comisión: $${s.barber_commission_amount.toLocaleString('es-AR')}` : 'Sin comisión'}
                      </span>
                      <span className="text-[11px] text-amber-300 block">
                        Barbería: ${s.shop_earnings.toLocaleString('es-AR')}
                      </span>
                    </div>

                    <div className="flex items-center justify-end space-x-1">
                      <button
                        onClick={() => api.downloadSaleInvoicePdf(s.id)}
                        className="p-1.5 text-amber-400 hover:bg-amber-500/10 rounded-lg transition-colors"
                        title="Descargar Factura PDF"
                      >
                        <FileText className="w-4 h-4" />
                      </button>
                      <button
                        onClick={() => handleSendWhatsApp(s)}
                        className="p-1.5 text-emerald-400 hover:bg-emerald-500/10 rounded-lg transition-colors"
                        title="Descargar PDF y Enviar por WhatsApp"
                      >
                        <Share2 className="w-4 h-4" />
                      </button>
                      {isAdmin && !s.is_settled && (
                        <button
                          onClick={() => setDeleteId(s.id)}
                          className="p-1.5 text-slate-400 hover:text-rose-400 hover:bg-slate-800 rounded-lg transition-colors"
                          title="Anular venta y reponer stock"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      )}
                    </div>
                  </div>
                </div>
              );
            })
          )}
        </div>
      </div>

      {/* Modal: Registrar Venta */}
      <Modal
        isOpen={isModalOpen}
        onClose={() => setIsModalOpen(false)}
        title="Registrar Venta de Producto"
        maxWidth="max-w-lg"
      >
        <form onSubmit={handleCreateSale} className="space-y-4 text-xs">
          {modalError && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 text-rose-400 rounded-xl">
              {modalError}
            </div>
          )}

          <div>
            <label className="block font-bold text-slate-300 mb-1">Producto a Vender *</label>
            <select
              value={productId}
              onChange={(e) => setProductId(e.target.value)}
              required
              className="w-full bg-slate-950 border border-slate-700 rounded-xl p-3 text-white"
            >
              {products.map(p => (
                <option key={p.id} value={p.id}>
                  {p.name} - ${p.sale_price.toLocaleString('es-AR')} ARS
                  {isRedemptionEnabled && p.discount_price != null ? ` (Canje: $${p.discount_price.toLocaleString('es-AR')})` : ''}
                  {` · Stock: ${p.stock_quantity}`}
                </option>
              ))}
            </select>
          </div>

          {/* Cliente */}
          <div className="p-3 bg-slate-950 border border-slate-800 rounded-xl space-y-2.5">
            <label className="block font-bold text-slate-300 flex items-center space-x-1.5">
              <User className="w-3.5 h-3.5 text-amber-400" />
              <span>Cliente (Existente o Nuevo)</span>
            </label>

            {selectedCustomer ? (
              <div className="flex items-center justify-between bg-emerald-500/10 border border-emerald-500/30 rounded-lg p-2.5">
                <div>
                  <span className="font-bold text-emerald-400 block">{selectedCustomer.full_name}</span>
                  <span className="text-[11px] text-slate-300">
                    {selectedCustomer.phone !== 'S/T' ? selectedCustomer.phone : 'Sin teléfono'} · ⭐ {selectedCustomer.loyalty_points} pts
                  </span>
                </div>
                <button
                  type="button"
                  onClick={() => { setSelectedCustomer(null); setCustomerSearch(''); }}
                  className="text-slate-400 hover:text-white p-1"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
            ) : (
              <>
                <div className="relative">
                  <Search className="w-3.5 h-3.5 text-slate-500 absolute left-3 top-3" />
                  <input
                    type="text"
                    placeholder="Buscar cliente registrado por nombre o teléfono..."
                    value={customerSearch}
                    onChange={(e) => setCustomerSearch(e.target.value)}
                    className="w-full bg-slate-900 border border-slate-700 rounded-lg pl-8 pr-3 py-2 text-white"
                  />
                </div>
                {filteredCustomers.length > 0 && (
                  <div className="bg-slate-900 border border-slate-700 rounded-lg divide-y divide-slate-800 max-h-36 overflow-y-auto">
                    {filteredCustomers.map(c => (
                      <button
                        key={c.id}
                        type="button"
                        onClick={() => {
                          setSelectedCustomer(c);
                          setCustomerSearch('');
                        }}
                        className="w-full text-left px-3 py-2 hover:bg-slate-800 flex items-center justify-between"
                      >
                        <span className="text-white font-semibold">{c.full_name} <span className="text-slate-400 font-normal">({c.phone})</span></span>
                        <span className="text-amber-400 font-bold">⭐ {c.loyalty_points} pts</span>
                      </button>
                    ))}
                  </div>
                )}
                <div className="grid grid-cols-2 gap-2 pt-1">
                  <input
                    type="text"
                    placeholder="Nombre cliente nuevo (opcional)"
                    value={newCustomerName}
                    onChange={(e) => setNewCustomerName(e.target.value)}
                    className="bg-slate-900 border border-slate-700 rounded-lg p-2 text-white"
                  />
                  <input
                    type="tel"
                    placeholder="WhatsApp / Teléfono (opcional)"
                    value={newCustomerPhone}
                    onChange={(e) => setNewCustomerPhone(e.target.value)}
                    className="bg-slate-900 border border-slate-700 rounded-lg p-2 text-white"
                  />
                </div>
              </>
            )}

            {/* Canje de puntos */}
            {canUsePointsDiscount && (
              <label className="flex items-center space-x-2.5 p-2.5 bg-cyan-500/10 border border-cyan-500/30 rounded-lg cursor-pointer">
                <input
                  type="checkbox"
                  checked={redeemPointsDiscount}
                  onChange={(e) => setRedeemPointsDiscount(e.target.checked)}
                  className="rounded border-cyan-500 text-cyan-500"
                />
                <Gift className="w-4 h-4 text-cyan-400 shrink-0" />
                <span className="text-cyan-300 font-bold">
                  Canjear {pointsRequired} pts por precio con descuento (${selectedProd.discount_price.toLocaleString('es-AR')} c/u)
                </span>
              </label>
            )}
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-bold text-slate-300 mb-1">Cantidad *</label>
              <input
                type="number"
                min="1"
                required
                value={quantity}
                onChange={(e) => setQuantity(parseInt(e.target.value) || 1)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-3 text-white text-base font-bold"
              />
            </div>

            <div>
              <label className="block font-bold text-slate-300 mb-1">Vendido por *</label>
              <select
                value={barberId}
                onChange={(e) => setBarberId(e.target.value)}
                disabled={!isAdmin}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-3 text-white disabled:opacity-70"
              >
                <option value="">Venta Directa de Administración</option>
                {barbers.map(b => (
                  <option key={b.id} value={b.id}>{b.full_name}</option>
                ))}
              </select>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-bold text-slate-300 mb-1">¿Quién cobró el dinero? *</label>
              <select
                value={collectedBy}
                onChange={(e) => setCollectedBy(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-3 text-white"
              >
                <option value="barber">💈 El Barbero</option>
                <option value="admin">🏢 Administración / Caja</option>
              </select>
            </div>

            <div>
              <label className="block font-bold text-slate-300 mb-1">Medio de Pago *</label>
              <select
                value={paymentMethod}
                onChange={(e) => setPaymentMethod(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-3 text-white"
              >
                <option value="cash">💵 Efectivo</option>
                <option value="transfer_shop">🏦 Transferencia a Barbería</option>
                <option value="transfer_barber">📱 Transferencia al Barbero</option>
              </select>
            </div>
          </div>

          {/* Live calculation breakdown */}
          <div className="p-3.5 bg-amber-500/10 border border-amber-500/30 rounded-xl space-y-1 text-xs">
            <div className="flex justify-between">
              <span className="text-slate-300">Total a Cobrar:</span>
              <strong className="text-white">${totalAmount.toLocaleString('es-AR')} ARS</strong>
            </div>
            {barberGetsComm && (
              <div className="flex justify-between">
                <span className="text-slate-300">
                  Comisión Barbero ({commType === 'fixed' ? 'Fija' : `${commValue}%`}):
                </span>
                <strong className="text-emerald-400">+${barberCommAmount.toLocaleString('es-AR')} ARS</strong>
              </div>
            )}
            <div className="flex justify-between">
              <span className="text-slate-300">Ingreso Barbería:</span>
              <strong className="text-amber-400">${shopEarnings.toLocaleString('es-AR')} ARS</strong>
            </div>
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
              {submitting ? 'Registrando...' : 'Confirmar Venta'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Modal: Venta Exitosa + Factura PDF y WhatsApp */}
      {createdSale && (
        <Modal
          isOpen={true}
          onClose={() => setCreatedSale(null)}
          title="¡Venta Registrada!"
          maxWidth="max-w-md"
        >
          <div className="space-y-4 text-xs">
            <div className="p-4 bg-emerald-500/10 border border-emerald-500/30 rounded-xl flex items-center space-x-3">
              <CheckCircle2 className="w-8 h-8 text-emerald-400 shrink-0" />
              <div>
                <p className="text-sm font-bold text-white">{createdSale.product_name} x{createdSale.quantity}</p>
                <p className="text-emerald-400 font-bold">Total: ${createdSale.total_amount.toLocaleString('es-AR')} ARS</p>
                {createdSale.customer_name && (
                  <p className="text-slate-300">Cliente: {createdSale.customer_name}</p>
                )}
              </div>
            </div>

            <p className="text-slate-400">
              {createdSale.customer_phone && createdSale.customer_phone !== 'S/T'
                ? `Puedes descargar la factura PDF y enviarla directo al WhatsApp del cliente (${createdSale.customer_phone}).`
                : 'El cliente no tiene número registrado. Puedes descargar la factura PDF y abrir WhatsApp para elegir el contacto.'}
            </p>

            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => api.downloadSaleInvoicePdf(createdSale.id)}
                className="py-2.5 px-3 bg-slate-800 hover:bg-slate-700 text-white font-bold rounded-xl flex items-center justify-center space-x-1.5"
              >
                <FileText className="w-4 h-4 text-amber-400" />
                <span>Descargar PDF</span>
              </button>
              <button
                type="button"
                onClick={() => handleSendWhatsApp(createdSale)}
                className="py-2.5 px-3 bg-emerald-500 hover:bg-emerald-600 text-slate-950 font-extrabold rounded-xl flex items-center justify-center space-x-1.5"
              >
                <Share2 className="w-4 h-4" />
                <span>Enviar WhatsApp</span>
              </button>
            </div>
          </div>
        </Modal>
      )}

      {/* Delete confirmation */}
      <ConfirmDialog
        isOpen={!!deleteId}
        onClose={() => setDeleteId(null)}
        onConfirm={handleDelete}
        title="Anular Venta"
        message="¿Estás seguro de anular esta venta? El stock del producto se restablecerá automáticamente."
        isDanger={true}
        confirmText="Sí, Anular Venta"
      />
    </div>
  );
};
