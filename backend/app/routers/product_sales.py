import io
from datetime import datetime
from typing import List, Optional
from fastapi import APIRouter, Depends, HTTPException, status, Response, Query
from sqlalchemy.orm import Session
from PIL import Image, ImageDraw, ImageFont
from backend.app.database import get_db
from backend.app.models import ProductSale, Product, User, Customer, LoyaltyTransaction, SystemSetting
from backend.app.schemas import ProductSaleCreate, ProductSaleBatchCreate, ProductSaleOut
from backend.app.auth import require_barber_or_admin, require_admin
from backend.app.utils import phones_match

router = APIRouter(prefix="/api/product-sales", tags=["Ventas de Productos de Reventa"])


def _get_setting(db: Session, key: str, default: str) -> str:
    s = db.query(SystemSetting).filter(SystemSetting.key == key).first()
    return s.value if s and s.value is not None else default


def _resolve_customer(db: Session, sale_in: ProductSaleCreate) -> Optional[Customer]:
    if sale_in.customer_id:
        cust = db.query(Customer).filter(Customer.id == sale_in.customer_id).first()
        if cust:
            return cust

    phone = sale_in.customer_phone.strip() if sale_in.customer_phone else ""
    name = sale_in.customer_name.strip() if sale_in.customer_name else ""

    if phone:
        all_customers = db.query(Customer).all()
        for c in all_customers:
            if phones_match(c.phone, phone):
                if name and (not c.full_name or c.full_name == "Cliente"):
                    c.full_name = name
                return c

    if name or phone:
        new_c = Customer(
            full_name=name if name else "Cliente",
            phone=phone if phone else "S/T",
            loyalty_points=0
        )
        db.add(new_c)
        db.flush()
        return new_c

    return None


@router.post("", response_model=ProductSaleOut, status_code=status.HTTP_201_CREATED)
def record_product_sale(
    sale_in: ProductSaleCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    # Check product
    product = db.query(Product).filter(Product.id == sale_in.product_id, Product.is_active == True).first()
    if not product:
        raise HTTPException(status_code=404, detail="Producto no encontrado o inactivo")
    if product.category != "resale":
        raise HTTPException(status_code=400, detail="Este ítem es un insumo interno, no un producto de reventa")
    if product.stock_quantity < sale_in.quantity:
        raise HTTPException(
            status_code=400,
            detail=f"Stock insuficiente para {product.name}. Stock disponible: {product.stock_quantity}"
        )

    # Determine barber seller
    barber_id = sale_in.barber_id
    if current_user.role == "barber":
        barber_id = current_user.id

    barber = None
    if barber_id:
        barber = db.query(User).filter(User.id == barber_id, User.is_active == True).first()

    # Resolve or create customer
    customer = _resolve_customer(db, sale_in)
    customer_id = customer.id if customer else None

    # Settings for loyalty & product discount redemption
    loyalty_enabled = _get_setting(db, "loyalty_program_enabled", "true").lower() != "false"
    redemption_enabled = _get_setting(db, "product_points_redemption_enabled", "false").lower() == "true"
    try:
        points_required = int(float(_get_setting(db, "points_for_product_discount", "50")))
    except Exception:
        points_required = 50

    used_points_discount = False
    points_redeemed = 0
    unit_price = product.sale_price

    if sale_in.redeem_points_discount:
        if not loyalty_enabled or not redemption_enabled:
            raise HTTPException(status_code=400, detail="El canje de puntos por descuento en productos está desactivado.")
        if product.discount_price is None:
            raise HTTPException(status_code=400, detail="Este producto no tiene un precio con descuento configurado.")
        if not customer:
            raise HTTPException(status_code=400, detail="Debes seleccionar un cliente registrado para canjear puntos.")
        if customer.loyalty_points < points_required:
            raise HTTPException(
                status_code=400,
                detail=f"El cliente tiene {customer.loyalty_points} pts y se requieren {points_required} pts."
            )

        customer.loyalty_points -= points_required
        used_points_discount = True
        points_redeemed = points_required
        unit_price = product.discount_price
        db.add(LoyaltyTransaction(
            customer_id=customer.id,
            points_change=-points_required,
            reason=f"Canje descuento producto: {product.name}",
            reference_id=f"sale_redeem_{product.id}"
        ))

    total_amount = unit_price * sale_in.quantity

    # Calculate barber commission using Admin Settings (percentage or fixed amount)
    comm_type = _get_setting(db, "product_commission_type", "percentage").lower()
    try:
        comm_val = float(_get_setting(db, "product_commission_value", "10"))
    except Exception:
        comm_val = 10.0

    if barber and barber.role == "barber":
        if comm_type == "fixed":
            comm_pct = 0.0
            comm_amt = min(total_amount, max(0.0, comm_val))
        else:
            comm_pct = max(0.0, comm_val)
            comm_amt = total_amount * (comm_pct / 100.0)
    else:
        comm_pct = 0.0
        comm_amt = 0.0

    shop_earnings = total_amount - comm_amt

    # Deduct stock
    product.stock_quantity -= sale_in.quantity

    # Award loyalty points on normal (non-redeemed) purchases if loyalty enabled
    points_awarded = 0
    if loyalty_enabled and customer and not used_points_discount and total_amount >= 100:
        points_awarded = int(total_amount / 100)
        if points_awarded > 0:
            customer.loyalty_points += points_awarded
            db.add(LoyaltyTransaction(
                customer_id=customer.id,
                points_change=points_awarded,
                reason=f"Compra: {product.name} x{sale_in.quantity}",
                reference_id=f"sale_{product.id}"
            ))

    sale = ProductSale(
        product_id=product.id,
        barber_id=barber.id if barber else None,
        customer_id=customer_id,
        quantity=sale_in.quantity,
        unit_price=unit_price,
        total_amount=total_amount,
        collected_by=sale_in.collected_by,
        payment_method=sale_in.payment_method,
        barber_commission_percentage=comm_pct,
        barber_commission_amount=comm_amt,
        shop_earnings=shop_earnings,
        loyalty_points_awarded=points_awarded,
        used_points_discount=used_points_discount,
        points_redeemed=points_redeemed,
        notes=sale_in.notes,
        is_settled=False,
        created_at=datetime.utcnow()
    )
    db.add(sale)
    db.commit()
    db.refresh(sale)

    out = ProductSaleOut.model_validate(sale)
    out.product_name = product.name
    out.barber_name = barber.full_name if barber else "Administración / Directo"
    if sale.customer:
        out.customer_name = sale.customer.full_name
        out.customer_phone = sale.customer.phone
    return out


@router.post("/batch", response_model=List[ProductSaleOut], status_code=status.HTTP_201_CREATED)
def record_product_sale_batch(
    batch_in: ProductSaleBatchCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    if not batch_in.items:
        raise HTTPException(status_code=400, detail="Debes seleccionar al menos un producto para vender.")

    barber_id = batch_in.barber_id
    if current_user.role == "barber":
        barber_id = current_user.id

    barber = None
    if barber_id:
        barber = db.query(User).filter(User.id == barber_id, User.is_active == True).first()

    # Resolve customer once
    customer = _resolve_customer(
        db,
        ProductSaleCreate(
            product_id=batch_in.items[0].product_id,
            customer_id=batch_in.customer_id,
            customer_name=batch_in.customer_name,
            customer_phone=batch_in.customer_phone,
            collected_by=batch_in.collected_by,
            payment_method=batch_in.payment_method,
        )
    )
    customer_id = customer.id if customer else None

    loyalty_enabled = _get_setting(db, "loyalty_program_enabled", "true").lower() != "false"
    redemption_enabled = _get_setting(db, "product_points_redemption_enabled", "false").lower() == "true"
    try:
        points_required = int(float(_get_setting(db, "points_for_product_discount", "50")))
    except Exception:
        points_required = 50

    comm_type = _get_setting(db, "product_commission_type", "percentage").lower()
    try:
        comm_val = float(_get_setting(db, "product_commission_value", "10"))
    except Exception:
        comm_val = 10.0

    created_sales = []
    now_dt = datetime.utcnow()
    fixed_commission_applied = False

    for item in batch_in.items:
        if item.quantity < 1:
            raise HTTPException(status_code=400, detail="La cantidad debe ser al menos 1.")
        product = db.query(Product).filter(Product.id == item.product_id, Product.is_active == True).first()
        if not product:
            raise HTTPException(status_code=404, detail=f"Producto #{item.product_id} no encontrado o inactivo")
        if product.category != "resale":
            raise HTTPException(status_code=400, detail=f"{product.name} es un insumo interno, no un producto de reventa")
        if product.stock_quantity < item.quantity:
            raise HTTPException(
                status_code=400,
                detail=f"Stock insuficiente para {product.name}. Disponible: {product.stock_quantity}"
            )

        used_points_discount = False
        points_redeemed = 0
        unit_price = product.sale_price

        if item.redeem_points_discount:
            if not loyalty_enabled or not redemption_enabled:
                raise HTTPException(status_code=400, detail="El canje de puntos por descuento en productos está desactivado.")
            if product.discount_price is None:
                raise HTTPException(status_code=400, detail=f"{product.name} no tiene precio con descuento configurado.")
            if not customer:
                raise HTTPException(status_code=400, detail="Debes seleccionar un cliente registrado para canjear puntos.")
            if customer.loyalty_points < points_required:
                raise HTTPException(
                    status_code=400,
                    detail=f"Puntos insuficientes para {product.name}. Tiene {customer.loyalty_points} pts y requiere {points_required} pts."
                )
            customer.loyalty_points -= points_required
            used_points_discount = True
            points_redeemed = points_required
            unit_price = product.discount_price
            db.add(LoyaltyTransaction(
                customer_id=customer.id,
                points_change=-points_required,
                reason=f"Canje descuento producto: {product.name}",
                reference_id=f"sale_redeem_{product.id}"
            ))

        total_amount = unit_price * item.quantity

        if barber and barber.role == "barber":
            if comm_type == "fixed":
                comm_pct = 0.0
                if not fixed_commission_applied:
                    comm_amt = min(total_amount, max(0.0, comm_val))
                    fixed_commission_applied = True
                else:
                    comm_amt = 0.0
            else:
                comm_pct = max(0.0, comm_val)
                comm_amt = total_amount * (comm_pct / 100.0)
        else:
            comm_pct = 0.0
            comm_amt = 0.0

        shop_earnings = total_amount - comm_amt
        product.stock_quantity -= item.quantity

        points_awarded = 0
        if loyalty_enabled and customer and not used_points_discount and total_amount >= 100:
            points_awarded = int(total_amount / 100)
            if points_awarded > 0:
                customer.loyalty_points += points_awarded
                db.add(LoyaltyTransaction(
                    customer_id=customer.id,
                    points_change=points_awarded,
                    reason=f"Compra: {product.name} x{item.quantity}",
                    reference_id=f"sale_{product.id}"
                ))

        sale = ProductSale(
            product_id=product.id,
            barber_id=barber.id if barber else None,
            customer_id=customer_id,
            quantity=item.quantity,
            unit_price=unit_price,
            total_amount=total_amount,
            collected_by=batch_in.collected_by,
            payment_method=batch_in.payment_method,
            barber_commission_percentage=comm_pct,
            barber_commission_amount=comm_amt,
            shop_earnings=shop_earnings,
            loyalty_points_awarded=points_awarded,
            used_points_discount=used_points_discount,
            points_redeemed=points_redeemed,
            notes=batch_in.notes,
            is_settled=False,
            created_at=now_dt
        )
        db.add(sale)
        created_sales.append((sale, product))

    db.commit()

    results = []
    for sale, product in created_sales:
        db.refresh(sale)
        out = ProductSaleOut.model_validate(sale)
        out.product_name = product.name
        out.barber_name = barber.full_name if barber else "Administración / Directo"
        if sale.customer:
            out.customer_name = sale.customer.full_name
            out.customer_phone = sale.customer.phone
        results.append(out)
    return results


@router.get("", response_model=List[ProductSaleOut])
def list_product_sales(
    barber_id: Optional[int] = None,
    is_settled: Optional[bool] = None,
    limit: int = 100,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    query = db.query(ProductSale)
    if current_user.role == "barber":
        query = query.filter(ProductSale.barber_id == current_user.id)
    elif barber_id is not None:
        query = query.filter(ProductSale.barber_id == barber_id)

    if is_settled is not None:
        query = query.filter(ProductSale.is_settled == is_settled)

    sales = query.order_by(ProductSale.created_at.desc()).limit(limit).all()
    results = []
    for s in sales:
        item = ProductSaleOut.model_validate(s)
        item.product_name = s.product.name if s.product else "Producto"
        item.barber_name = s.barber.full_name if s.barber else "Administración"
        if s.customer:
            item.customer_name = s.customer.full_name
            item.customer_phone = s.customer.phone
        results.append(item)
    return results


def _load_font(size: int, bold: bool = False):
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "/System/Library/Fonts/Helvetica.ttc",
        "/Library/Fonts/Arial.ttf"
    ]
    for path in candidates:
        try:
            return ImageFont.truetype(path, size)
        except Exception:
            continue
    return ImageFont.load_default()


@router.get("/invoice-batch.pdf")
def download_batch_invoice_pdf(
    ids: str = Query(..., description="IDs separados por coma"),
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    try:
        id_list = [int(x.strip()) for x in ids.split(",") if x.strip()]
    except ValueError:
        raise HTTPException(status_code=400, detail="IDs inválidos")

    sales = db.query(ProductSale).filter(ProductSale.id.in_(id_list)).order_by(ProductSale.id.asc()).all()
    if not sales:
        raise HTTPException(status_code=404, detail="Ventas no encontradas")
    if current_user.role == "barber" and any(s.barber_id != current_user.id for s in sales):
        raise HTTPException(status_code=403, detail="No tienes permiso para ver esta factura")

    first = sales[0]
    shop_name = _get_setting(db, "barbershop_name", "BarberShop Elite")
    shop_phone = _get_setting(db, "barbershop_phone", "")
    shop_addr = _get_setting(db, "barbershop_address", "")

    w = 900
    h = max(1200, 560 + len(sales) * 85)
    img = Image.new("RGB", (w, h), "white")
    draw = ImageDraw.Draw(img)

    f_title = _load_font(38, bold=True)
    f_sub = _load_font(22, bold=False)
    f_h2 = _load_font(26, bold=True)
    f_body = _load_font(22, bold=False)
    f_bold = _load_font(22, bold=True)
    f_total = _load_font(34, bold=True)

    draw.rectangle([0, 0, w, 170], fill="#0f172a")
    draw.text((50, 35), shop_name, fill="#f59e0b", font=f_title)
    if shop_addr:
        draw.text((50, 88), shop_addr, fill="#cbd5e1", font=f_sub)
    if shop_phone:
        draw.text((50, 120), f"Tel: {shop_phone}", fill="#94a3b8", font=f_sub)

    draw.text((w - 290, 45), f"FACTURA #{first.id:05d}", fill="#ffffff", font=f_h2)
    draw.text((w - 290, 85), first.created_at.strftime("%d/%m/%Y %H:%M"), fill="#cbd5e1", font=f_sub)

    y = 215
    draw.text((50, y), "DATOS DEL CLIENTE", fill="#0f172a", font=f_h2)
    y += 40
    cust_name = first.customer.full_name if first.customer else "Cliente Ocasional"
    cust_phone = first.customer.phone if (first.customer and first.customer.phone != "S/T") else "No registrado"
    draw.text((50, y), f"Cliente: {cust_name}", fill="#334155", font=f_body)
    y += 34
    draw.text((50, y), f"Teléfono: {cust_phone}", fill="#334155", font=f_body)
    y += 34
    vendedor = first.barber.full_name if first.barber else "Administración"
    draw.text((50, y), f"Atendido por: {vendedor}", fill="#334155", font=f_body)

    y += 55
    draw.line([(50, y), (w - 50, y)], fill="#cbd5e1", width=2)
    y += 20

    draw.rectangle([50, y, w - 50, y + 48], fill="#f1f5f9")
    draw.text((65, y + 12), "Producto", fill="#0f172a", font=f_bold)
    draw.text((480, y + 12), "Cant.", fill="#0f172a", font=f_bold)
    draw.text((590, y + 12), "Unitario", fill="#0f172a", font=f_bold)
    draw.text((740, y + 12), "Subtotal", fill="#0f172a", font=f_bold)
    y += 65

    grand_total = 0.0
    total_points_awarded = 0
    for s in sales:
        prod_name = s.product.name if s.product else "Producto"
        draw.text((65, y), prod_name[:32], fill="#1e293b", font=f_body)
        draw.text((495, y), str(s.quantity), fill="#1e293b", font=f_body)
        draw.text((590, y), f"${s.unit_price:,.0f}", fill="#1e293b", font=f_body)
        draw.text((740, y), f"${s.total_amount:,.0f}", fill="#1e293b", font=f_bold)
        y += 36
        if s.used_points_discount:
            draw.text((65, y), f"  * Descuento aplicado (-{s.points_redeemed} pts)", fill="#059669", font=f_sub)
            y += 30
        grand_total += s.total_amount
        total_points_awarded += s.loyalty_points_awarded or 0
        y += 12

    if total_points_awarded > 0:
        draw.text((65, y), f"* Puntos sumados en esta compra: +{total_points_awarded} pts", fill="#d97706", font=f_sub)
        y += 36

    y += 20
    draw.line([(50, y), (w - 50, y)], fill="#cbd5e1", width=2)
    y += 30

    pay_label = "Efectivo" if first.payment_method == "cash" else "Transferencia"
    draw.text((50, y), f"Método de Pago: {pay_label}", fill="#334155", font=f_body)
    draw.text((540, y - 5), f"TOTAL: ${grand_total:,.0f} ARS", fill="#0f172a", font=f_total)

    draw.text((50, h - 90), "Gracias por elegirnos — Comprobante no válido como factura fiscal AFIP.", fill="#94a3b8", font=f_sub)

    buf = io.BytesIO()
    img.save(buf, format="PDF", resolution=150.0)
    return Response(
        content=buf.getvalue(),
        media_type="application/pdf",
        headers={"Content-Disposition": f"attachment; filename=factura_venta_{first.id}.pdf"}
    )


@router.get("/{sale_id}/invoice.pdf")
def download_sale_invoice_pdf(
    sale_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    sale = db.query(ProductSale).filter(ProductSale.id == sale_id).first()
    if not sale:
        raise HTTPException(status_code=404, detail="Venta no encontrada")
    if current_user.role == "barber" and sale.barber_id != current_user.id:
        raise HTTPException(status_code=403, detail="No tienes permiso para ver esta factura")

    shop_name = _get_setting(db, "barbershop_name", "BarberShop Elite")
    shop_phone = _get_setting(db, "barbershop_phone", "")
    shop_addr = _get_setting(db, "barbershop_address", "")

    # Render clean A5-like receipt/invoice canvas and save as PDF via Pillow
    w, h = 900, 1200
    img = Image.new("RGB", (w, h), "white")
    draw = ImageDraw.Draw(img)

    f_title = _load_font(38, bold=True)
    f_sub = _load_font(22, bold=False)
    f_h2 = _load_font(26, bold=True)
    f_body = _load_font(22, bold=False)
    f_bold = _load_font(22, bold=True)
    f_total = _load_font(34, bold=True)

    # Header bar
    draw.rectangle([0, 0, w, 170], fill="#0f172a")
    draw.text((50, 35), shop_name, fill="#f59e0b", font=f_title)
    if shop_addr:
        draw.text((50, 88), shop_addr, fill="#cbd5e1", font=f_sub)
    if shop_phone:
        draw.text((50, 120), f"Tel: {shop_phone}", fill="#94a3b8", font=f_sub)

    draw.text((w - 290, 45), f"FACTURA #{sale.id:05d}", fill="#ffffff", font=f_h2)
    draw.text((w - 290, 85), sale.created_at.strftime("%d/%m/%Y %H:%M"), fill="#cbd5e1", font=f_sub)

    y = 215
    draw.text((50, y), "DATOS DEL CLIENTE", fill="#0f172a", font=f_h2)
    y += 40
    cust_name = sale.customer.full_name if sale.customer else "Cliente Ocasional"
    cust_phone = sale.customer.phone if (sale.customer and sale.customer.phone != "S/T") else "No registrado"
    draw.text((50, y), f"Cliente: {cust_name}", fill="#334155", font=f_body)
    y += 34
    draw.text((50, y), f"Teléfono: {cust_phone}", fill="#334155", font=f_body)
    y += 34
    vendedor = sale.barber.full_name if sale.barber else "Administración"
    draw.text((50, y), f"Atendido por: {vendedor}", fill="#334155", font=f_body)

    y += 55
    draw.line([(50, y), (w - 50, y)], fill="#cbd5e1", width=2)
    y += 20

    # Table header
    draw.rectangle([50, y, w - 50, y + 48], fill="#f1f5f9")
    draw.text((65, y + 12), "Producto", fill="#0f172a", font=f_bold)
    draw.text((480, y + 12), "Cant.", fill="#0f172a", font=f_bold)
    draw.text((590, y + 12), "Unitario", fill="#0f172a", font=f_bold)
    draw.text((740, y + 12), "Subtotal", fill="#0f172a", font=f_bold)
    y += 65

    prod_name = sale.product.name if sale.product else "Producto"
    draw.text((65, y), prod_name[:32], fill="#1e293b", font=f_body)
    draw.text((495, y), str(sale.quantity), fill="#1e293b", font=f_body)
    draw.text((590, y), f"${sale.unit_price:,.0f}", fill="#1e293b", font=f_body)
    draw.text((740, y), f"${sale.total_amount:,.0f}", fill="#1e293b", font=f_bold)
    y += 45

    if sale.used_points_discount:
        draw.text((65, y), f"* Descuento aplicado por canje de {sale.points_redeemed} pts", fill="#059669", font=f_sub)
        y += 38

    if sale.loyalty_points_awarded > 0:
        draw.text((65, y), f"* Puntos sumados en esta compra: +{sale.loyalty_points_awarded} pts", fill="#d97706", font=f_sub)
        y += 38

    y += 35
    draw.line([(50, y), (w - 50, y)], fill="#cbd5e1", width=2)
    y += 30

    pay_label = "Efectivo" if sale.payment_method == "cash" else "Transferencia"
    draw.text((50, y), f"Método de Pago: {pay_label}", fill="#334155", font=f_body)
    draw.text((540, y - 5), f"TOTAL: ${sale.total_amount:,.0f} ARS", fill="#0f172a", font=f_total)

    if sale.notes:
        y += 65
        draw.text((50, y), f"Notas: {sale.notes[:70]}", fill="#64748b", font=f_sub)

    draw.text((50, h - 90), "Gracias por elegirnos — Comprobante no válido como factura fiscal AFIP.", fill="#94a3b8", font=f_sub)

    buf = io.BytesIO()
    img.save(buf, format="PDF", resolution=150.0)
    pdf_bytes = buf.getvalue()

    return Response(
        content=pdf_bytes,
        media_type="application/pdf",
        headers={"Content-Disposition": f"attachment; filename=factura_venta_{sale_id}.pdf"}
    )


@router.delete("/{sale_id}")
def delete_product_sale(
    sale_id: int,
    db: Session = Depends(get_db),
    admin: User = Depends(require_admin)
):
    sale = db.query(ProductSale).filter(ProductSale.id == sale_id).first()
    if not sale:
        raise HTTPException(status_code=404, detail="Venta no encontrada")
    if sale.is_settled:
        raise HTTPException(status_code=400, detail="No se puede anular una venta ya liquidada en cierre de caja")

    # Restore stock
    if sale.product:
        sale.product.stock_quantity += sale.quantity

    db.delete(sale)
    db.commit()
    return {"message": "Venta anulada y stock devuelto"}
