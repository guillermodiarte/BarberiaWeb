import React, { useState, useEffect } from 'react';
import {
  ShoppingBag, Plus, Trash2, CheckCircle2, FileText, Share2,
  User, Gift, Search, X, Minus, Package
} from 'lucide-react';
import { api } from '../../api';
import { Modal, ConfirmDialog } from '../../components/common/Modal';
import PhoneConflictModal from '../components/PhoneConflictModal';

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

  // New Multi-Product Sale Modal
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [isCatalogOpen, setIsCatalogOpen] = useState(false);
  const [phoneConflict, setPhoneConflict] = useState(null);
  const [conflictLoading, setConflictLoading] = useState(false);
  const [catalogSearch, setCatalogSearch] = useState('');
  const [cartItems, setCartItems] = useState([]); // [{ product, quantity, redeemPointsDiscount }]
  const [barberId, setBarberId] = useState('');
  const [collectedBy, setCollectedBy] = useState('barber');
  const [paymentMethod, setPaymentMethod] = useState('cash');
  const [modalError, setModalError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // Customer selection / creation
  const [customerSearch, setCustomerSearch] = useState('');
  const [selectedCustomer, setSelectedCustomer] = useState(null);
  const [newCustomerName, setNewCustomerName] = useState('');
  const [newCustomerPhone, setNewCustomerPhone] = useState('');

  // Post-sale batch invoice modal
  const [createdBatchSales, setCreatedBatchSales] = useState(null);

  // Delete
  const [deleteId, setDeleteId] = useState(null);

  const isAdmin = user?.role === 'admin' || user?.role === 'superadmin';
  const isSuperAdmin = user?.role === 'superadmin';
  const isLoyaltyEnabled = settings.loyalty_program_enabled !== 'false';
  const isRedemptionEnabled = isLoyaltyEnabled && settings.product_points_redemption_enabled === 'true';
  const pointsRequired = parseInt(settings.points_for_product_discount || '50', 10) || 50;
  const commType = (settings.product_commission_type || 'percentage').toLowerCase();
  const commValue = parseFloat(settings.product_commission_value || '10') || 0;

  const loadData = async () => {
    try {
      const [salesRes, prodRes, barbRes, custRes, pubSet] = await Promise.all([
        api.getProductSales(),
        api.getInventory({ category: 'resale' }),
        api.getBarbers(false),
        api.getCustomers({ limit: 500 }).catch(() => []),
        api.getPublicSettings().catch(() => ({}))
      ]);
      setSales(salesRes || []);
      setProducts(prodRes || []);
      setBarbers(barbRes || []);
      setCustomers(custRes || []);
      setSettings(pubSet || {});

      if (!barberId) {
        if (!isAdmin) {
          setBarberId(String(user.id));
        } else if (barbRes && barbRes.length > 0) {
          setBarberId(String(barbRes[0].id));
        }
      }
    } catch (err) {
      console.error('Error cargando ventas:', err);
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
    setCartItems([]);
    setCustomerSearch('');
    setSelectedCustomer(null);
    setNewCustomerName('');
    setNewCustomerPhone('');
    setIsModalOpen(true);
    // Refrescar catálogo y clientes al abrir para ver altas recientes desde la app móvil
    loadData();
  };

  const toggleOrAddProductToCart = (prod) => {
    if (prod.stock_quantity <= 0) return;
    setCartItems(prev => {
      const existing = prev.find(i => i.product.id === prod.id);
      if (existing) {
        if (existing.quantity < prod.stock_quantity) {
          return prev.map(i => i.product.id === prod.id ? { ...i, quantity: i.quantity + 1 } : i);
        }
        return prev;
      }
      return [...prev, { product: prod, quantity: 1, redeemPointsDiscount: false }];
    });
  };

  const updateCartQuantity = (prodId, delta) => {
    setCartItems(prev =>
      prev
        .map(i => {
          if (i.product.id !== prodId) return i;
          const nextQty = i.quantity + delta;
          if (nextQty <= 0) return null;
          if (nextQty > i.product.stock_quantity) return i;
          return { ...i, quantity: nextQty };
        })
        .filter(Boolean)
    );
  };

  const toggleCartRedeem = (prodId) => {
    setCartItems(prev =>
      prev.map(i => i.product.id === prodId ? { ...i, redeemPointsDiscount: !i.redeemPointsDiscount } : i)
    );
  };

  const handleCreateSale = async (e) => {
    e.preventDefault();
    if (cartItems.length === 0) {
      setModalError('Selecciona al menos un producto de la cuadrícula');
      return;
    }

    setSubmitting(true);
    setModalError('');
    try {
      const payload = {
        items: cartItems.map(i => ({
          product_id: i.product.id,
          quantity: i.quantity,
          redeem_points_discount: i.redeemPointsDiscount
        })),
        barber_id: barberId ? parseInt(barberId) : null,
        customer_id: selectedCustomer ? selectedCustomer.id : null,
        customer_name: !selectedCustomer && newCustomerName.trim() ? newCustomerName.trim() : null,
        customer_phone: !selectedCustomer && newCustomerPhone.trim() ? newCustomerPhone.trim() : null,
        collected_by: collectedBy,
        payment_method: paymentMethod
      };

      const resList = await api.createProductSaleBatch(payload);
      setIsModalOpen(false);
      setCreatedBatchSales(resList);
      loadData();
    } catch (err) {
      if (err.status === 409 && err.detail?.code === 'PHONE_ALREADY_EXISTS') {
        setPhoneConflict({
          existingCustomer: err.detail.existing_customer,
          message: err.detail.message,
          pendingPayload: {
            items: cartItems.map(i => ({
              product_id: i.product.id,
              quantity: i.quantity,
              redeem_points_discount: i.redeemPointsDiscount
            })),
            barber_id: barberId ? parseInt(barberId) : null,
            customer_id: selectedCustomer ? selectedCustomer.id : null,
            customer_name: !selectedCustomer && newCustomerName.trim() ? newCustomerName.trim() : null,
            customer_phone: !selectedCustomer && newCustomerPhone.trim() ? newCustomerPhone.trim() : null,
            collected_by: collectedBy,
            payment_method: paymentMethod
          }
        });
      } else {
        setModalError(err.message || 'Error al registrar venta');
      }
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

  const handleSendWhatsAppBatch = async (salesList) => {
    const ids = salesList.map(s => s.id);
    try {
      await api.downloadBatchInvoicePdf(ids);
    } catch (e) {
      console.error(e);
    }
    const first = salesList[0];
    const shopName = settings.barbershop_name || 'BarberShop Elite';
    const grandTotal = salesList.reduce((acc, s) => acc + s.total_amount, 0);
    const itemsText = salesList.map(s => `• ${s.product_name} x${s.quantity} ($${s.total_amount.toLocaleString('es-AR')})`).join('\n');
    const msg = `Hola${first.customer_name ? ` ${first.customer_name}` : ''}! Te compartimos el comprobante de tu compra en ${shopName}:\n${itemsText}\n*Total: $${grandTotal.toLocaleString('es-AR')} ARS*\n(Adjuntamos tu factura PDF #${String(first.id).padStart(5, '0')})`;
    const waPhone = normalizePhoneForWa(first.customer_phone);
    const url = waPhone
      ? `https://wa.me/${waPhone}?text=${encodeURIComponent(msg)}`
      : `https://wa.me/?text=${encodeURIComponent(msg)}`;
    window.open(url, '_blank');
  };

  const totalAmount = cartItems.reduce((acc, i) => {
    const unit = i.redeemPointsDiscount && i.product.discount_price != null ? i.product.discount_price : i.product.sale_price;
    return acc + unit * i.quantity;
  }, 0);

  const selectedBarberObj = barbers.find(b => String(b.id) === String(barberId));
  const barberGetsComm = selectedBarberObj && selectedBarberObj.role === 'barber';
  const barberCommAmount = barberGetsComm && totalAmount > 0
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
            Selección visual en cuadrícula, ventas multi-producto, puntos, comisión automática y factura PDF por WhatsApp.
          </p>
        </div>

        <button
          onClick={handleOpenCreate}
          className="px-5 py-2.5 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl text-xs transition-all shadow-lg shadow-amber-500/20 flex items-center space-x-2"
        >
          <Plus className="w-4 h-4 text-slate-950" />
          <span>Registrar Venta de Productos</span>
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
                          onClick={() => handleSendWhatsAppBatch([s])}
                          className="px-2 py-1 bg-emerald-500/15 text-emerald-400 border border-emerald-500/30 rounded-lg text-[10px] font-bold flex items-center space-x-1"
                        >
                          <Share2 className="w-3 h-3" />
                          <span>WhatsApp</span>
                        </button>
                        {(isSuperAdmin || (isAdmin && !s.is_settled)) && (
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
                        onClick={() => handleSendWhatsAppBatch([s])}
                        className="p-1.5 text-emerald-400 hover:bg-emerald-500/10 rounded-lg transition-colors"
                        title="Descargar PDF y Enviar por WhatsApp"
                      >
                        <Share2 className="w-4 h-4" />
                      </button>
                      {(isSuperAdmin || (isAdmin && !s.is_settled)) && (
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

      {/* Modal: Registrar Venta Multi-Producto */}
      <Modal
        isOpen={isModalOpen}
        onClose={() => setIsModalOpen(false)}
        title="Registrar Venta de Productos"
        maxWidth="max-w-2xl"
      >
        <form onSubmit={handleCreateSale} className="space-y-4 text-xs">
          {modalError && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 text-rose-400 rounded-xl">
              {modalError}
            </div>
          )}

          {/* Botón selector que abre la pantalla/modal de catálogo con buscador */}
          <div className="flex items-center justify-between gap-3 p-3 bg-slate-950 border border-slate-800 rounded-xl">
            <div>
              <span className="font-bold text-white block">Productos a Vender</span>
              <span className="text-[11px] text-slate-400">
                {cartItems.length === 0
                  ? `${products.length} productos disponibles en catálogo`
                  : `${cartItems.reduce((a, b) => a + b.quantity, 0)} unidad(es) en ${cartItems.length} producto(s)`}
              </span>
            </div>
            <button
              type="button"
              onClick={() => { setCatalogSearch(''); setIsCatalogOpen(true); }}
              className="px-4 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl flex items-center space-x-1.5 transition-all active:scale-95 shrink-0"
            >
              <ShoppingBag className="w-3.5 h-3.5" />
              <span>{cartItems.length === 0 ? 'Seleccionar Productos' : 'Agregar / Editar'}</span>
            </button>
          </div>

          {/* Carrito seleccionado */}
          {cartItems.length > 0 && (
            <div className="p-3 bg-slate-950 border border-slate-800 rounded-xl space-y-2">
              <div className="flex items-center justify-between">
                <span className="font-bold text-amber-400">Productos en esta venta ({cartItems.length})</span>
                <button type="button" onClick={() => setCartItems([])} className="text-[11px] text-slate-400 hover:text-rose-400">
                  Vaciar
                </button>
              </div>
              <div className="divide-y divide-slate-800/70">
                {cartItems.map(item => {
                  const canRedeemItem =
                    isRedemptionEnabled &&
                    item.product.discount_price != null &&
                    selectedCustomer &&
                    selectedCustomer.loyalty_points >= pointsRequired;
                  const unitP = item.redeemPointsDiscount && item.product.discount_price != null
                    ? item.product.discount_price
                    : item.product.sale_price;

                  return (
                    <div key={item.product.id} className="py-2 space-y-1.5">
                      <div className="flex items-center justify-between gap-2">
                        <div className="min-w-0 flex-1">
                          <p className="font-bold text-white truncate">{item.product.name}</p>
                          <p className="text-[11px] text-slate-400">${unitP.toLocaleString('es-AR')} c/u · Subtotal: <strong className="text-amber-400">${(unitP * item.quantity).toLocaleString('es-AR')}</strong></p>
                        </div>
                        <div className="flex items-center space-x-1.5">
                          <button type="button" onClick={() => updateCartQuantity(item.product.id, -1)} className="p-1 bg-slate-800 rounded hover:bg-slate-700 text-white">
                            <Minus className="w-3 h-3" />
                          </button>
                          <span className="font-bold text-white px-1.5">{item.quantity}</span>
                          <button type="button" onClick={() => updateCartQuantity(item.product.id, 1)} className="p-1 bg-slate-800 rounded hover:bg-slate-700 text-white">
                            <Plus className="w-3 h-3" />
                          </button>
                        </div>
                      </div>
                      {canRedeemItem && (
                        <label className="flex items-center space-x-2 text-[11px] text-cyan-300 cursor-pointer">
                          <input
                            type="checkbox"
                            checked={item.redeemPointsDiscount}
                            onChange={() => toggleCartRedeem(item.product.id)}
                            className="rounded border-cyan-500 text-cyan-500"
                          />
                          <Gift className="w-3.5 h-3.5 text-cyan-400" />
                          <span>Canjear {pointsRequired} pts (${item.product.discount_price.toLocaleString('es-AR')} c/u)</span>
                        </label>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>
          )}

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
          </div>

          <div className="grid grid-cols-3 gap-2.5">
            <div>
              <label className="block font-bold text-slate-300 mb-1">Vendido por *</label>
              <select
                value={barberId}
                onChange={(e) => setBarberId(e.target.value)}
                disabled={!isAdmin}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white disabled:opacity-70"
              >
                <option value="">Administración</option>
                {barbers.map(b => (
                  <option key={b.id} value={b.id}>{b.full_name}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-bold text-slate-300 mb-1">¿Quién cobró? *</label>
              <select
                value={collectedBy}
                onChange={(e) => setCollectedBy(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              >
                <option value="barber">💈 El Barbero</option>
                <option value="admin">🏢 La Casa</option>
              </select>
            </div>
            <div>
              <label className="block font-bold text-slate-300 mb-1">Medio de Pago *</label>
              <select
                value={paymentMethod}
                onChange={(e) => setPaymentMethod(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              >
                <option value="cash">💵 Efectivo</option>
                <option value="transfer_shop">🏦 Transf. Barbería</option>
                <option value="transfer_barber">📱 Transf. Barbero</option>
              </select>
            </div>
          </div>

          {/* Live calculation breakdown (comisión solo visible para admin en el cobro) */}
          <div className="p-3.5 bg-amber-500/10 border border-amber-500/30 rounded-xl space-y-1 text-xs">
            <div className="flex justify-between">
              <span className="text-slate-300">Total a Cobrar:</span>
              <strong className="text-white">${totalAmount.toLocaleString('es-AR')} ARS</strong>
            </div>
            {isAdmin && barberGetsComm && (
              <>
                <div className="flex justify-between">
                  <span className="text-slate-300">
                    Comisión Barbero ({commType === 'fixed' ? 'Fija' : `${commValue}%`}):
                  </span>
                  <strong className="text-emerald-400">+${barberCommAmount.toLocaleString('es-AR')} ARS</strong>
                </div>
                <div className="flex justify-between">
                  <span className="text-slate-300">Ingreso Barbería:</span>
                  <strong className="text-amber-400">${shopEarnings.toLocaleString('es-AR')} ARS</strong>
                </div>
              </>
            )}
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
              disabled={submitting || cartItems.length === 0}
              className="px-5 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-bold rounded-xl disabled:opacity-50"
            >
              {submitting ? 'Registrando...' : `Confirmar Venta ($${totalAmount.toLocaleString('es-AR')})`}
            </button>
          </div>
        </form>
      </Modal>

      {/* Modal Catálogo de Productos con Buscador */}
      {isCatalogOpen && (
        <Modal
          isOpen={true}
          onClose={() => setIsCatalogOpen(false)}
          title="Catálogo de Productos"
          maxWidth="max-w-3xl"
        >
          <div className="space-y-4 text-xs">
            <div className="relative">
              <Search className="w-4 h-4 text-slate-400 absolute left-3 top-3" />
              <input
                type="text"
                autoFocus
                placeholder="Buscar producto por nombre o descripción..."
                value={catalogSearch}
                onChange={(e) => setCatalogSearch(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl pl-9 pr-8 py-2.5 text-white text-sm focus:outline-none focus:border-amber-500"
              />
              {catalogSearch && (
                <button
                  type="button"
                  onClick={() => setCatalogSearch('')}
                  className="absolute right-3 top-3 text-slate-400 hover:text-white"
                >
                  <X className="w-4 h-4" />
                </button>
              )}
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3 max-h-[55vh] overflow-y-auto pr-1">
              {products
                .filter(p =>
                  !catalogSearch.trim() ||
                  p.name.toLowerCase().includes(catalogSearch.toLowerCase()) ||
                  (p.description && p.description.toLowerCase().includes(catalogSearch.toLowerCase()))
                )
                .map(p => {
                  const inCart = cartItems.find(i => i.product.id === p.id);
                  const outOfStock = p.stock_quantity <= 0;
                  return (
                    <button
                      key={p.id}
                      type="button"
                      disabled={outOfStock}
                      onClick={() => toggleOrAddProductToCart(p)}
                      className={`relative text-left rounded-xl border p-2.5 transition-all flex flex-col justify-between ${
                        inCart
                          ? 'bg-amber-500/15 border-amber-500 shadow-md shadow-amber-500/10'
                          : outOfStock
                          ? 'bg-slate-950/40 border-slate-800/50 opacity-50 cursor-not-allowed'
                          : 'bg-slate-950 border-slate-800 hover:border-slate-600'
                      }`}
                    >
                      {inCart && (
                        <span className="absolute -top-1.5 -right-1.5 bg-amber-500 text-slate-950 font-extrabold text-[10px] px-2 py-0.5 rounded-full shadow">
                          x{inCart.quantity}
                        </span>
                      )}
                      <div className="w-full h-24 rounded-lg bg-slate-900 border border-slate-800 overflow-hidden mb-2 flex items-center justify-center">
                        {p.image_url ? (
                          <img src={p.image_url} alt={p.name} className="w-full h-full object-cover" />
                        ) : (
                          <Package className="w-8 h-8 text-slate-600" />
                        )}
                      </div>
                      <div>
                        <p className="font-bold text-white text-[11px] leading-tight line-clamp-2">{p.name}</p>
                        <div className="flex items-center justify-between mt-1.5">
                          <span className="text-amber-400 font-extrabold text-xs">${p.sale_price.toLocaleString('es-AR')}</span>
                          <span className={`text-[10px] ${p.stock_quantity > 0 ? 'text-emerald-400' : 'text-rose-400'}`}>
                            Stk: {p.stock_quantity}
                          </span>
                        </div>
                        {isRedemptionEnabled && p.discount_price != null && (
                          <span className="text-[10px] text-cyan-400 font-semibold block">
                            Canje: ${p.discount_price.toLocaleString('es-AR')}
                          </span>
                        )}
                      </div>
                    </button>
                  );
                })}
            </div>

            <div className="flex items-center justify-between pt-2 border-t border-slate-800">
              <span className="text-slate-300 font-semibold">
                {cartItems.length} producto(s) · Total: <strong className="text-amber-400">${totalAmount.toLocaleString('es-AR')} ARS</strong>
              </span>
              <button
                type="button"
                onClick={() => setIsCatalogOpen(false)}
                className="px-5 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl"
              >
                Confirmar Selección
              </button>
            </div>
          </div>
        </Modal>
      )}

      {/* Modal: Venta Exitosa + Factura PDF Única y WhatsApp */}
      {createdBatchSales && createdBatchSales.length > 0 && (
        <Modal
          isOpen={true}
          onClose={() => setCreatedBatchSales(null)}
          title="¡Venta Registrada!"
          maxWidth="max-w-md"
        >
          <div className="space-y-4 text-xs">
            <div className="p-4 bg-emerald-500/10 border border-emerald-500/30 rounded-xl space-y-1.5">
              <div className="flex items-center space-x-2 text-emerald-400 font-bold text-sm">
                <CheckCircle2 className="w-5 h-5" />
                <span>Comprobante generado</span>
              </div>
              {createdBatchSales.map(s => (
                <div key={s.id} className="flex justify-between text-slate-200">
                  <span>{s.product_name} x{s.quantity}</span>
                  <strong>${s.total_amount.toLocaleString('es-AR')}</strong>
                </div>
              ))}
              <div className="pt-2 border-t border-emerald-500/20 flex justify-between text-white font-extrabold text-sm">
                <span>TOTAL:</span>
                <span>${createdBatchSales.reduce((a, b) => a + b.total_amount, 0).toLocaleString('es-AR')} ARS</span>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => api.downloadBatchInvoicePdf(createdBatchSales.map(s => s.id))}
                className="py-2.5 px-3 bg-slate-800 hover:bg-slate-700 text-white font-bold rounded-xl flex items-center justify-center space-x-1.5"
              >
                <FileText className="w-4 h-4 text-amber-400" />
                <span>Descargar PDF</span>
              </button>
              <button
                type="button"
                onClick={() => handleSendWhatsAppBatch(createdBatchSales)}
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

      <PhoneConflictModal
        conflict={phoneConflict}
        loading={conflictLoading}
        onReassign={async () => {
          if (!phoneConflict) return;
          setConflictLoading(true);
          try {
            const resList = await api.createProductSaleBatch({
              ...phoneConflict.pendingPayload,
              reassign_phone: true,
            });
            setPhoneConflict(null);
            setIsModalOpen(false);
            setCreatedBatchSales(resList);
            loadData();
          } catch (err) {
            setModalError(err.message || 'Error al registrar venta');
            setPhoneConflict(null);
          } finally {
            setConflictLoading(false);
          }
        }}
        onEditPhone={() => setPhoneConflict(null)}
      />
    </div>
  );
};
