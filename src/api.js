// API client for BarberShop Elite

const API_BASE = '/api';

export function getStoredToken() {
  return localStorage.getItem('barbershop_token');
}

export function setStoredToken(token) {
  if (token) {
    localStorage.setItem('barbershop_token', token);
  } else {
    localStorage.removeItem('barbershop_token');
  }
}

export function getStoredUser() {
  try {
    const raw = localStorage.getItem('barbershop_user');
    return raw ? JSON.parse(raw) : null;
  } catch (e) {
    return null;
  }
}

export function setStoredUser(user) {
  if (user) {
    localStorage.setItem('barbershop_user', JSON.stringify(user));
  } else {
    localStorage.removeItem('barbershop_user');
  }
}

export async function apiRequest(endpoint, options = {}) {
  const token = getStoredToken();
  const isFormData = options.body instanceof FormData;
  const headers = {
    ...(isFormData ? {} : { 'Content-Type': 'application/json' }),
    ...(options.headers || {})
  };

  if (token && !headers['Authorization']) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  const response = await fetch(`${API_BASE}${endpoint}`, {
    ...options,
    headers
  });

  if (response.status === 401) {
    // If unauthorized, clear session
    setStoredToken(null);
    setStoredUser(null);
  }

  const data = await response.json().catch(() => null);

  if (!response.ok) {
    const detail = data?.detail;
    const errorMsg = typeof detail === 'string'
      ? detail
      : (detail?.message || data?.message || `Error ${response.status}: ${response.statusText}`);
    const err = new Error(errorMsg);
    err.status = response.status;
    err.detail = detail;
    err.data = data;
    throw err;
  }

  return data;
}

export const api = {
  // Auth
  login: async (email, password) => {
    const data = await apiRequest('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password })
    });
    setStoredToken(data.access_token);
    setStoredUser(data.user);
    return data;
  },
  getMe: () => apiRequest('/auth/me'),
  logout: () => {
    setStoredToken(null);
    setStoredUser(null);
  },

  // Services
  getServices: (includeInactive = false) => apiRequest(`/services?include_inactive=${includeInactive}`),
  createService: (data) => apiRequest('/services', { method: 'POST', body: JSON.stringify(data) }),
  updateService: (id, data) => apiRequest(`/services/${id}`, { method: 'PUT', body: JSON.stringify(data) }),
  setDefaultService: (id) => apiRequest(`/services/${id}/set-default`, { method: 'POST' }),
  deleteService: (id) => apiRequest(`/services/${id}`, { method: 'DELETE' }),
  massUpdatePrices: (percentage, roundTo = 100, serviceIds = null) =>
    apiRequest('/services/mass-update-price', {
      method: 'POST',
      body: JSON.stringify({ percentage, round_to: roundTo, service_ids: serviceIds })
    }),

  // Barbers
  getBarbers: (includeInactive = false, includeAdmins = false) => apiRequest(`/barbers?include_inactive=${includeInactive}&include_admins=${includeAdmins}`),
  getPublicBarbers: () => apiRequest('/barbers/public'),
  createBarber: (data) => apiRequest('/barbers', { method: 'POST', body: JSON.stringify(data) }),
  updateBarber: (id, data) => apiRequest(`/barbers/${id}`, { method: 'PUT', body: JSON.stringify(data) }),
  toggleBarber: (id) => apiRequest(`/barbers/${id}`, { method: 'DELETE' }),
  deleteBarber: (id) => apiRequest(`/barbers/${id}/hard-delete`, { method: 'DELETE' }),

  // Service Records (Cortes - CRM)
  getServiceRecords: (params = {}) => {
    const query = new URLSearchParams(params).toString();
    return apiRequest(`/service-records?${query}`);
  },
  createServiceRecord: (data) => apiRequest('/service-records', { method: 'POST', body: JSON.stringify(data) }),
  updateServiceRecord: (id, data) => apiRequest(`/service-records/${id}`, { method: 'PUT', body: JSON.stringify(data) }),
  deleteServiceRecord: (id) => apiRequest(`/service-records/${id}`, { method: 'DELETE' }),
  uploadCutReceipt: (file) => {
    const fd = new FormData();
    fd.append('file', file);
    return apiRequest('/service-records/upload-receipt', { method: 'POST', body: fd });
  },
  attachCutReceipt: (id, file) => {
    const fd = new FormData();
    fd.append('file', file);
    return apiRequest(`/service-records/${id}/receipt`, { method: 'POST', body: fd });
  },

  // Inventory & Stock
  getInventory: (params = {}) => {
    const query = new URLSearchParams(params).toString();
    return apiRequest(`/inventory?${query}`);
  },
  createProduct: (data) => apiRequest('/inventory', { method: 'POST', body: JSON.stringify(data) }),
  updateProduct: (id, data) => apiRequest(`/inventory/${id}`, { method: 'PUT', body: JSON.stringify(data) }),
  adjustStock: (id, quantityChange, reason = 'Ajuste manual') =>
    apiRequest(`/inventory/${id}/adjust-stock`, {
      method: 'POST',
      body: JSON.stringify({ quantity_change: quantityChange, reason })
    }),
  deleteProduct: (id) => apiRequest(`/inventory/${id}`, { method: 'DELETE' }),
  getSalonAssets: () => apiRequest('/inventory/assets'),
  createSalonAsset: (data) => apiRequest('/inventory/assets', { method: 'POST', body: JSON.stringify(data) }),
  updateSalonAsset: (id, data) => apiRequest(`/inventory/assets/${id}`, { method: 'PUT', body: JSON.stringify(data) }),
  deleteSalonAsset: (id) => apiRequest(`/inventory/assets/${id}`, { method: 'DELETE' }),
  uploadSalonAssetPhoto: async (file) => {
    const token = localStorage.getItem('barber_token');
    const formData = new FormData();
    formData.append('file', file);
    const res = await fetch(`${API_BASE}/inventory/assets/upload-photo`, {
      method: 'POST',
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      body: formData,
    });
    if (!res.ok) {
      const err = await res.json().catch(() => ({}));
      throw new Error(err.detail || 'Error al subir foto');
    }
    return res.json();
  },

  // Product Sales
  getProductSales: (params = {}) => {
    const query = new URLSearchParams(params).toString();
    return apiRequest(`/product-sales?${query}`);
  },
  createProductSale: (data) => apiRequest('/product-sales', { method: 'POST', body: JSON.stringify(data) }),
  createProductSaleBatch: (data) => apiRequest('/product-sales/batch', { method: 'POST', body: JSON.stringify(data) }),
  deleteProductSale: (id) => apiRequest(`/product-sales/${id}`, { method: 'DELETE' }),
  downloadBatchInvoicePdf: async (ids) => {
    const token = localStorage.getItem('barber_token');
    const resp = await fetch(`/api/product-sales/invoice-batch.pdf?ids=${ids.join(',')}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {}
    });
    if (!resp.ok) throw new Error('No se pudo generar la factura PDF');
    const blob = await resp.blob();
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `factura_venta_${ids[0]}.pdf`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.URL.revokeObjectURL(url);
  },
  downloadSaleInvoicePdf: async (id) => {
    const token = localStorage.getItem('barber_token');
    const resp = await fetch(`/api/product-sales/${id}/invoice.pdf`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {}
    });
    if (!resp.ok) throw new Error('No se pudo generar la factura PDF');
    const blob = await resp.blob();
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `factura_venta_${id}.pdf`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.URL.revokeObjectURL(url);
  },

  // Expenses
  getExpenses: (params = {}) => {
    const query = new URLSearchParams(params).toString();
    return apiRequest(`/expenses?${query}`);
  },
  createExpense: (data) => apiRequest('/expenses', { method: 'POST', body: JSON.stringify(data) }),
  deleteExpense: (id) => apiRequest(`/expenses/${id}`, { method: 'DELETE' }),

  // Cash Closing & Settlements (Control de Caja)
  getCashClosingPreview: (startDate, endDate, barberId = null) => {
    const params = new URLSearchParams();
    if (startDate) params.append('start_date', startDate);
    if (endDate) params.append('end_date', endDate);
    if (barberId) params.append('barber_id', barberId);
    return apiRequest(`/cash-closing/preview?${params.toString()}`);
  },
  getBarbersStatus: () => apiRequest('/cash-closing/barbers-status'),
  closeCashRegister: (data) => apiRequest('/cash-closing/close', { method: 'POST', body: JSON.stringify(data) }),
  getCashClosingHistory: (closingType = null, barberId = null) => {
    const params = new URLSearchParams();
    if (closingType) params.append('closing_type', closingType);
    if (barberId) params.append('barber_id', barberId);
    const qs = params.toString();
    return apiRequest(`/cash-closing/history${qs ? `?${qs}` : ''}`);
  },
  getCashClosingDetail: (id) => apiRequest(`/cash-closing/${id}`),
  getCashClosingReport: (id) => apiRequest(`/cash-closing/${id}/report`),
  deleteCashClosing: (id) => apiRequest(`/cash-closing/${id}`, { method: 'DELETE' }),
  resetAllFinanceData: () => apiRequest('/cash-closing/reset-finance', { method: 'POST' }),

  // Customers & Loyalty
  getCustomers: (search = '') => apiRequest(`/customers?search=${encodeURIComponent(search)}`),
  getCustomerLookup: (query) => apiRequest(`/customers/lookup?query=${encodeURIComponent(query)}`),
  getCustomerHistory: (id) => apiRequest(`/customers/${id}/history`),
  createCustomer: (data) => apiRequest('/customers', { method: 'POST', body: JSON.stringify(data) }),
  updateCustomer: (id, data) => apiRequest(`/customers/${id}`, { method: 'PUT', body: JSON.stringify(data) }),
  deleteCustomer: (id) => apiRequest(`/customers/${id}`, { method: 'DELETE' }),

  // Rewards
  getRewards: () => apiRequest('/rewards'),
  createReward: (data) => apiRequest('/rewards', { method: 'POST', body: JSON.stringify(data) }),
  updateReward: (id, data) => apiRequest(`/rewards/${id}`, { method: 'PUT', body: JSON.stringify(data) }),
  deleteReward: (id) => apiRequest(`/rewards/${id}`, { method: 'DELETE' }),
  redeemReward: (customerId, rewardId) =>
    apiRequest('/rewards/redeem', {
      method: 'POST',
      body: JSON.stringify({ customer_id: customerId, reward_id: rewardId })
    }),

  // Bookings
  getPublicSettings: () => apiRequest('/settings/public'),
  createPublicBooking: (data) => apiRequest('/bookings/public', { method: 'POST', body: JSON.stringify(data) }),
  getBookings: (params = {}) => {
    const query = new URLSearchParams(params).toString();
    return apiRequest(`/bookings?${query}`);
  },
  updateBookingStatus: (id, data) => apiRequest(`/bookings/${id}/status`, { method: 'PUT', body: JSON.stringify(data) }),
  deleteBooking: (id) => apiRequest(`/bookings/${id}`, { method: 'DELETE' }),

  // Settings
  getSettings: () => apiRequest('/settings'),
  updateSetting: (key, value) => apiRequest(`/settings/${key}`, { method: 'PUT', body: JSON.stringify({ value }) }),

  // Media & Uploads
  uploadMedia: (formData) => apiRequest('/media/upload', {
    method: 'POST',
    body: formData
  }),
  getMedia: (folder = '') => apiRequest(`/media${folder ? `?folder=${encodeURIComponent(folder)}` : ''}`),
  deleteMedia: (folder, filename) => apiRequest(`/media/${encodeURIComponent(folder)}/${encodeURIComponent(filename)}`, {
    method: 'DELETE'
  }),

  // Stats
  getDashboardStats: () => apiRequest('/stats/dashboard'),

  // Backups & Restauración
  getBackups: () => apiRequest('/backups'),
  createDbBackup: () => apiRequest('/backups/db', { method: 'POST' }),
  downloadDbBackup: async (filename = '') => {
    const token = getStoredToken();
    const urlPath = filename
      ? `/api/backups/db/download?filename=${encodeURIComponent(filename)}`
      : '/api/backups/db/download';
    const resp = await fetch(urlPath, {
      headers: token ? { Authorization: `Bearer ${token}` } : {}
    });
    if (!resp.ok) throw new Error('No se pudo descargar el backup de la base de datos');
    const blob = await resp.blob();
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename || `barbershop_db_${new Date().toISOString().slice(0, 10)}.db`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.URL.revokeObjectURL(url);
  },
  restoreDbBackup: (file) => {
    const fd = new FormData();
    fd.append('file', file);
    return apiRequest('/backups/db/restore', { method: 'POST', body: fd });
  },
  createMediaBackup: () => apiRequest('/backups/media', { method: 'POST' }),
  downloadMediaBackup: async (filename = '') => {
    const token = getStoredToken();
    const urlPath = filename
      ? `/api/backups/media/download?filename=${encodeURIComponent(filename)}`
      : '/api/backups/media/download';
    const resp = await fetch(urlPath, {
      headers: token ? { Authorization: `Bearer ${token}` } : {}
    });
    if (!resp.ok) throw new Error('No se pudo descargar el backup de galería');
    const blob = await resp.blob();
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename || `barbershop_galeria_${new Date().toISOString().slice(0, 10)}.zip`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    window.URL.revokeObjectURL(url);
  },
  restoreMediaBackup: (file) => {
    const fd = new FormData();
    fd.append('file', file);
    return apiRequest('/backups/media/restore', { method: 'POST', body: fd });
  },
  deleteBackup: (kind, filename) => apiRequest(`/backups/${kind}/${encodeURIComponent(filename)}`, { method: 'DELETE' }),
};

