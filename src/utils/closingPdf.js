const fmtARS = (n) => `$${Math.round(n || 0).toLocaleString('es-AR')} ARS`;

const fmtDateTime = (iso) => {
  if (!iso) return '—';
  const d = new Date(iso.endsWith('Z') ? iso : `${iso}Z`);
  if (Number.isNaN(d.getTime())) return iso.slice(0, 16).replace('T', ' ');
  return d.toLocaleString('es-AR', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
};

const PAYMENT_LABELS = {
  cash: 'Efectivo',
  transfer_shop: 'Transf. Salón',
  transfer_barber: 'Transf. Barbero',
  bonified: 'Bonificado',
};

const openPrintWindow = (title, htmlBody) => {
  const win = window.open('', '_blank', 'width=920,height=740');
  if (!win) {
    alert('Por favor habilita las ventanas emergentes para generar el PDF.');
    return;
  }
  win.document.write(`<!DOCTYPE html>
<html lang="es">
<head>
  <meta charset="UTF-8" />
  <title>${title}</title>
  <style>
    * { box-sizing: border-box; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      color: #0f172a;
      margin: 0;
      padding: 28px;
      background: #ffffff;
      font-size: 12px;
      line-height: 1.45;
    }
    .header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      border-bottom: 3px solid #f59e0b;
      padding-bottom: 14px;
      margin-bottom: 18px;
    }
    .brand { font-size: 20px; font-weight: 800; color: #0f172a; }
    .subtitle { font-size: 12px; color: #475569; margin-top: 2px; }
    .meta { text-align: right; font-size: 11px; color: #475569; }
    .highlight {
      padding: 14px 18px;
      border-radius: 10px;
      margin-bottom: 18px;
      border: 1.5px solid #cbd5e1;
      background: #f8fafc;
    }
    .highlight.pay { background: #ecfdf5; border-color: #10b981; }
    .highlight.collect { background: #fff1f2; border-color: #f43f5e; }
    .highlight-label { font-size: 10px; text-transform: uppercase; letter-spacing: 0.06em; color: #475569; font-weight: 700; }
    .highlight-value { font-size: 20px; font-weight: 800; margin-top: 4px; color: #0f172a; }
    .grid {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 10px;
      margin-bottom: 18px;
    }
    .card {
      border: 1px solid #e2e8f0;
      border-radius: 8px;
      padding: 10px;
      background: #f8fafc;
    }
    .card-label { font-size: 10px; color: #64748b; text-transform: uppercase; font-weight: 700; }
    .card-val { font-size: 15px; font-weight: 800; margin-top: 3px; color: #0f172a; }
    h3 { font-size: 13px; font-weight: 800; margin: 18px 0 8px; color: #0f172a; text-transform: uppercase; letter-spacing: 0.04em; }
    table { width: 100%; border-collapse: collapse; margin-bottom: 14px; font-size: 11px; }
    th { background: #0f172a; color: #ffffff; text-align: left; padding: 7px 8px; font-size: 10px; text-transform: uppercase; }
    td { padding: 7px 8px; border-bottom: 1px solid #e2e8f0; }
    tr:nth-child(even) td { background: #f8fafc; }
    .num { text-align: right; font-variant-numeric: tabular-nums; font-weight: 600; }
    .footer { margin-top: 24px; padding-top: 10px; border-top: 1px solid #e2e8f0; font-size: 10px; color: #64748b; display: flex; justify-content: space-between; }
    @media print {
      body { padding: 12px; }
      .no-print { display: none; }
    }
  </style>
</head>
<body>
  ${htmlBody}
  <script>
    window.onload = function() {
      setTimeout(function() { window.print(); }, 250);
    };
  </script>
</body>
</html>`);
  win.document.close();
};

export const exportBarberSettlementPdf = (report, barberSummary, barbershopName = 'BarberShop') => {
  const bId = barberSummary?.barber_id;
  const barberName = barberSummary?.barber_name || report.barber_name || 'Barbero';
  const services = (report.services || []).filter((s) => !bId || s.barber_id === bId);
  const sales = (report.sales || []).filter((s) => !bId || s.barber_id === bId);

  const totalEarned = barberSummary?.total_barber_earnings ?? report.total_barber_payouts ?? 0;
  const heldByBarber = barberSummary?.money_held_by_barber ?? 0;
  const debtor = barberSummary?.debtor || 'shop_owes_barber';
  const netDebt = barberSummary?.net_debt_amount ?? totalEarned;

  const statusClass = debtor === 'shop_owes_barber' ? 'pay' : debtor === 'barber_owes_shop' ? 'collect' : '';
  const statusHeadline =
    debtor === 'shop_owes_barber'
      ? `Entregar al Barbero: ${fmtARS(netDebt)}`
      : debtor === 'barber_owes_shop'
        ? `El Barbero debe entregar al Salón: ${fmtARS(netDebt)}`
        : 'Saldo Saldado ($0 ARS)';

  const servicesRows = services
    .map(
      (s) => `
      <tr>
        <td>${fmtDateTime(s.created_at)}</td>
        <td>${s.service_name}</td>
        <td>${s.customer_name || 'Ocasional'}</td>
        <td>${PAYMENT_LABELS[s.payment_method] || s.payment_method}</td>
        <td class="num">${fmtARS(s.price)}</td>
        <td class="num">${fmtARS(s.barber_earnings)}</td>
      </tr>`
    )
    .join('');

  const salesRows = sales
    .map(
      (sl) => `
      <tr>
        <td>${fmtDateTime(sl.created_at)}</td>
        <td>${sl.product_name} (x${sl.quantity})</td>
        <td>${PAYMENT_LABELS[sl.payment_method] || sl.payment_method}</td>
        <td class="num">${fmtARS(sl.total_amount)}</td>
        <td class="num">${fmtARS(sl.barber_commission_amount)}</td>
      </tr>`
    )
    .join('');

  const html = `
    <div class="header">
      <div>
        <div class="brand">${barbershopName}</div>
        <div class="subtitle">Comprobante de Liquidación de Barbero · <strong>${barberName}</strong></div>
      </div>
      <div class="meta">
        <div><strong>Cierre #${report.id}</strong></div>
        <div>Fecha: ${fmtDateTime(report.created_at)}</div>
        <div>Responsable: ${report.closed_by_name || 'Admin'}</div>
      </div>
    </div>

    <div class="highlight ${statusClass}">
      <div class="highlight-label">Resultado de Liquidación</div>
      <div class="highlight-value">${statusHeadline}</div>
      ${barberSummary?.summary_text ? `<div class="subtitle">${barberSummary.summary_text}</div>` : ''}
    </div>

    <div class="grid">
      <div class="card">
        <div class="card-label">Cortes Realizados</div>
        <div class="card-val">${services.length}</div>
      </div>
      <div class="card">
        <div class="card-label">Total Facturado</div>
        <div class="card-val">${fmtARS(services.reduce((a, b) => a + (b.price || 0), 0) + sales.reduce((a, b) => a + (b.total_amount || 0), 0))}</div>
      </div>
      <div class="card">
        <div class="card-label">Ganancia del Barbero</div>
        <div class="card-val">${fmtARS(totalEarned)}</div>
      </div>
      <div class="card">
        <div class="card-label">Retenido por Barbero</div>
        <div class="card-val">${fmtARS(heldByBarber)}</div>
      </div>
    </div>

    <h3>Detalle de Cortes (${services.length})</h3>
    <table>
      <thead>
        <tr>
          <th>Fecha / Hora</th>
          <th>Servicio</th>
          <th>Cliente</th>
          <th>Medio de Pago</th>
          <th class="num">Total Corte</th>
          <th class="num">Ganó Barbero</th>
        </tr>
      </thead>
      <tbody>
        ${servicesRows || '<tr><td colspan="6">Sin cortes en este cierre.</td></tr>'}
      </tbody>
    </table>

    ${
      sales.length > 0
        ? `
      <h3>Comisiones por Venta de Productos (${sales.length})</h3>
      <table>
        <thead>
          <tr>
            <th>Fecha / Hora</th>
            <th>Producto</th>
            <th>Medio de Pago</th>
            <th class="num">Total Venta</th>
            <th class="num">Comisión Barbero</th>
          </tr>
        </thead>
        <tbody>${salesRows}</tbody>
      </table>`
        : ''
    }

    <div class="footer">
      <span>${report.notes || 'Liquidación de turno'}</span>
      <span>Generado el ${fmtDateTime(new Date().toISOString())}</span>
    </div>
  `;

  openPrintWindow(`Liquidación ${barberName} - Cierre #${report.id}`, html);
};

export const exportOwnerClosingPdf = (report, barbershopName = 'BarberShop') => {
  const services = report.services || [];
  const sales = report.sales || [];
  const summaries = report.barber_summaries || [];

  const summaryRows = summaries
    .map(
      (b) => `
      <tr>
        <td><strong>${b.barber_name}</strong></td>
        <td class="num">${b.cuts_count || 0}</td>
        <td class="num">${fmtARS((b.cuts_gross || 0) + (b.sales_gross || 0))}</td>
        <td class="num">${fmtARS(b.total_barber_earnings || 0)}</td>
        <td class="num">${fmtARS((b.cuts_shop_earnings || 0) + (b.sales_shop_earnings || 0))}</td>
        <td>${b.summary_text || '—'}</td>
      </tr>`
    )
    .join('');

  const servicesRows = services
    .map(
      (s) => `
      <tr>
        <td>${fmtDateTime(s.created_at)}</td>
        <td>${s.barber_name}</td>
        <td>${s.service_name}</td>
        <td>${s.customer_name || 'Ocasional'}</td>
        <td>${PAYMENT_LABELS[s.payment_method] || s.payment_method}</td>
        <td class="num">${fmtARS(s.price)}</td>
        <td class="num">${fmtARS(s.barber_earnings)}</td>
        <td class="num">${fmtARS(s.shop_earnings)}</td>
      </tr>`
    )
    .join('');

  const salesRows = sales
    .map(
      (sl) => `
      <tr>
        <td>${fmtDateTime(sl.created_at)}</td>
        <td>${sl.barber_name}</td>
        <td>${sl.product_name} (x${sl.quantity})</td>
        <td>${PAYMENT_LABELS[sl.payment_method] || sl.payment_method}</td>
        <td class="num">${fmtARS(sl.total_amount)}</td>
        <td class="num">${fmtARS(sl.barber_commission_amount)}</td>
        <td class="num">${fmtARS(sl.shop_earnings)}</td>
      </tr>`
    )
    .join('');

  const html = `
    <div class="header">
      <div>
        <div class="brand">${barbershopName}</div>
        <div class="subtitle">Reporte de Liquidación para Dueño / Administración</div>
      </div>
      <div class="meta">
        <div><strong>Cierre #${report.id}</strong> (${report.closing_type === 'barber_shift' ? `Turno ${report.barber_name}` : 'Global'})</div>
        <div>Fecha: ${fmtDateTime(report.created_at)}</div>
        <div>Cerrado por: ${report.closed_by_name || 'Admin'}</div>
      </div>
    </div>

    <div class="grid">
      <div class="card">
        <div class="card-label">Ingresos Brutos</div>
        <div class="card-val">${fmtARS(report.total_gross_revenue)}</div>
      </div>
      <div class="card">
        <div class="card-label">Efectivo en Caja</div>
        <div class="card-val">${fmtARS(report.total_cash_drawer)}</div>
      </div>
      <div class="card">
        <div class="card-label">Comisiones Barberos</div>
        <div class="card-val">${fmtARS(report.total_barber_payouts)}</div>
      </div>
      <div class="card">
        <div class="card-label">Ganancia Dueño / Salón</div>
        <div class="card-val">${fmtARS(report.net_admin_profit)}</div>
      </div>
    </div>

    ${
      summaries.length > 0
        ? `
      <h3>Resumen por Barbero</h3>
      <table>
        <thead>
          <tr>
            <th>Barbero</th>
            <th class="num">Cortes</th>
            <th class="num">Facturado</th>
            <th class="num">Ganó Barbero</th>
            <th class="num">Ganó Salón</th>
            <th>Saldo de Liquidación</th>
          </tr>
        </thead>
        <tbody>${summaryRows}</tbody>
      </table>`
        : ''
    }

    <h3>Detalle de Cortes y Ganancia del Salón (${services.length})</h3>
    <table>
      <thead>
        <tr>
          <th>Fecha / Hora</th>
          <th>Barbero</th>
          <th>Servicio</th>
          <th>Cliente</th>
          <th>Pago</th>
          <th class="num">Precio</th>
          <th class="num">Barbero</th>
          <th class="num">Dueño / Salón</th>
        </tr>
      </thead>
      <tbody>
        ${servicesRows || '<tr><td colspan="8">Sin cortes registrados.</td></tr>'}
      </tbody>
    </table>

    ${
      sales.length > 0
        ? `
      <h3>Detalle de Ventas de Productos (${sales.length})</h3>
      <table>
        <thead>
          <tr>
            <th>Fecha / Hora</th>
            <th>Vendedor</th>
            <th>Producto</th>
            <th>Pago</th>
            <th class="num">Total</th>
            <th class="num">Com. Barbero</th>
            <th class="num">Dueño / Salón</th>
          </tr>
        </thead>
        <tbody>${salesRows}</tbody>
      </table>`
        : ''
    }

    <div class="footer">
      <span>${report.notes || 'Reporte interno de cierre'}</span>
      <span>Generado el ${fmtDateTime(new Date().toISOString())}</span>
    </div>
  `;

  openPrintWindow(`Reporte Dueño - Cierre #${report.id}`, html);
};

export const buildWhatsAppSettlementUrl = (report, barberSummary, barbershopName = 'BarberShop') => {
  const bId = barberSummary?.barber_id;
  const barberName = barberSummary?.barber_name || report.barber_name || 'Barbero';
  const services = (report.services || []).filter((s) => !bId || s.barber_id === bId);
  const totalEarned = barberSummary?.total_barber_earnings ?? report.total_barber_payouts ?? 0;
  const heldByBarber = barberSummary?.money_held_by_barber ?? 0;
  const debtor = barberSummary?.debtor || 'shop_owes_barber';
  const netDebt = barberSummary?.net_debt_amount ?? totalEarned;

  const saldoText =
    debtor === 'shop_owes_barber'
      ? `A entregarte: ${fmtARS(netDebt)}`
      : debtor === 'barber_owes_shop'
        ? `A entregar al salón: ${fmtARS(netDebt)}`
        : 'Saldo al día ($0 ARS)';

  const msg = [
    `*${barbershopName} - Liquidación #${report.id}*`,
    `Barbero: *${barberName}*`,
    `Cortes realizados: *${services.length}*`,
    `Tu ganancia total: *${fmtARS(totalEarned)}*`,
    `Dinero retenido: ${fmtARS(heldByBarber)}`,
    `*${saldoText}*`,
  ].join('\n');

  const rawPhone = (barberSummary?.barber_phone || '').replace(/\D/g, '');
  const base = rawPhone ? `https://wa.me/${rawPhone}` : 'https://wa.me/';
  return `${base}?text=${encodeURIComponent(msg)}`;
};
