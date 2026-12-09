import re
from typing import List, Optional
from fastapi import APIRouter, Depends, HTTPException, status, Query
from sqlalchemy.orm import Session
from sqlalchemy import or_
from backend.app.database import get_db
from backend.app.models import Customer, LoyaltyTransaction, User
from backend.app.schemas import CustomerCreate, CustomerUpdate, CustomerOut, LoyaltyTransactionOut
from backend.app.auth import require_barber_or_admin, require_admin
from backend.app.utils import matches_customer_search, phones_match, normalize_phone

router = APIRouter(prefix="/api/customers", tags=["Clientes y Fidelización"])


def handle_phone_uniqueness(
    db: Session,
    phone_str: Optional[str],
    exclude_customer_id: Optional[int] = None,
    reassign_phone: bool = False,
) -> None:
    """Checks if phone_str already belongs to another customer.
    If reassign_phone is False, raises HTTP 409 with conflict details.
    If reassign_phone is True, clears the previous customer's phone to 'S/T' without deleting them.
    """
    clean = (phone_str or "").strip()
    if not clean or clean.upper() == "S/T":
        return

    query = db.query(Customer)
    if exclude_customer_id is not None:
        query = query.filter(Customer.id != exclude_customer_id)

    for existing in query.all():
        if phones_match(existing.phone, clean):
            if reassign_phone:
                existing.phone = "S/T"
            else:
                raise HTTPException(
                    status_code=status.HTTP_409_CONFLICT,
                    detail={
                        "code": "PHONE_ALREADY_EXISTS",
                        "message": f"Ya existe un cliente registrado con este número de teléfono: '{existing.full_name}' ({existing.phone})",
                        "existing_customer": {
                            "id": existing.id,
                            "full_name": existing.full_name,
                            "phone": existing.phone,
                            "loyalty_points": existing.loyalty_points,
                        },
                    },
                )


def resolve_customer_for_transaction(
    db: Session,
    customer_id: Optional[int] = None,
    customer_name: Optional[str] = None,
    customer_phone: Optional[str] = None,
    customer_dni: Optional[str] = None,
    reassign_phone: bool = False,
    require_phone_if_missing: bool = False,
) -> Optional[Customer]:
    """Resolves an existing customer by ID (updating missing phone if needed) or creates a new one,
    raising HTTP 409 if the entered phone already belongs to another customer and reassign_phone is False.
    """
    phone_clean = (customer_phone or "").strip()
    name_clean = (customer_name or "").strip()
    dni_clean = (customer_dni or "").strip()

    if customer_id:
        cust = db.query(Customer).filter(Customer.id == customer_id).first()
        if not cust:
            return None
        has_no_phone = not cust.phone or cust.phone.strip().upper() == "S/T"
        if has_no_phone:
            if phone_clean and phone_clean.upper() != "S/T":
                handle_phone_uniqueness(db, phone_clean, exclude_customer_id=cust.id, reassign_phone=reassign_phone)
                cust.phone = phone_clean
            elif require_phone_if_missing:
                raise HTTPException(
                    status_code=400,
                    detail="Este cliente no tiene número de teléfono registrado. Ingresá su nuevo número para continuar.",
                )
        return cust

    if phone_clean and phone_clean.upper() != "S/T":
        handle_phone_uniqueness(db, phone_clean, reassign_phone=reassign_phone)
        new_c = Customer(
            full_name=name_clean or "Cliente",
            phone=phone_clean,
            dni=dni_clean or None,
            loyalty_points=0,
        )
        db.add(new_c)
        db.flush()
        return new_c

    if dni_clean:
        existing_dni = db.query(Customer).filter(Customer.dni == dni_clean).first()
        if existing_dni:
            if name_clean and (not existing_dni.full_name or existing_dni.full_name == "Cliente"):
                existing_dni.full_name = name_clean
            return existing_dni
        new_c = Customer(
            full_name=name_clean or "Cliente",
            phone="S/T",
            dni=dni_clean,
            loyalty_points=0,
        )
        db.add(new_c)
        db.flush()
        return new_c

    if name_clean:
        new_c = Customer(
            full_name=name_clean,
            phone="S/T",
            loyalty_points=0,
        )
        db.add(new_c)
        db.flush()
        return new_c

    return None

@router.get("", response_model=List[CustomerOut])
def list_customers(
    search: Optional[str] = Query(None, description="Buscar por nombre, teléfono o DNI (inteligente con acentos y formatos)"),
    limit: int = 50,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    all_customers = db.query(Customer).order_by(Customer.loyalty_points.desc(), Customer.full_name.asc()).all()
    for c in all_customers:
        c.cuts_count = len(c.service_records) if c.service_records else 0
        c.last_visit = max([r.created_at for r in c.service_records], default=None) if c.service_records else None

    # Handle search string safely
    search_str = search if isinstance(search, str) else None
    if not search_str or not search_str.strip():
        return all_customers[:limit]

    search_query = search_str.strip()
    filtered = [c for c in all_customers if matches_customer_search(c, search_query)]
    return filtered[:limit]

@router.get("/lookup")
def lookup_customer_by_phone_or_dni(
    query: str,
    db: Session = Depends(get_db)
):
    """Fast lookup for client to check their points balance"""
    q_str = query.strip()
    q_digits = re.sub(r"\D", "", q_str)
    all_custs = db.query(Customer).all()
    
    found = None
    for c in all_custs:
        if phones_match(c.phone, q_str):
            found = c
            break
        if c.dni and q_digits and re.sub(r"\D", "", c.dni) == q_digits:
            found = c
            break

    if not found:
        raise HTTPException(status_code=404, detail="Cliente no encontrado con ese teléfono o DNI")

    return {
        "id": found.id,
        "full_name": found.full_name,
        "phone": found.phone,
        "dni": found.dni,
        "loyalty_points": found.loyalty_points
    }

@router.get("/{customer_id}", response_model=CustomerOut)
def get_customer(customer_id: int, db: Session = Depends(get_db), current_user: User = Depends(require_barber_or_admin)):
    cust = db.query(Customer).filter(Customer.id == customer_id).first()
    if not cust:
        raise HTTPException(status_code=404, detail="Cliente no encontrado")
    cust.cuts_count = len(cust.service_records) if cust.service_records else 0
    cust.last_visit = max([r.created_at for r in cust.service_records], default=None) if cust.service_records else None
    return cust

@router.get("/{customer_id}/history", response_model=List[LoyaltyTransactionOut])
def get_customer_points_history(
    customer_id: int,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    cust = db.query(Customer).filter(Customer.id == customer_id).first()
    if not cust:
        raise HTTPException(status_code=404, detail="Cliente no encontrado")
    return db.query(LoyaltyTransaction).filter(
        LoyaltyTransaction.customer_id == customer_id
    ).order_by(LoyaltyTransaction.created_at.desc()).all()

@router.post("", response_model=CustomerOut, status_code=status.HTTP_201_CREATED)
def create_customer(
    cust_in: CustomerCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    # Check phone uniqueness using intelligent normalization (e.g. 3513146924 vs +5493513146924)
    handle_phone_uniqueness(db, cust_in.phone, reassign_phone=bool(cust_in.reassign_phone))

    customer = Customer(
        full_name=cust_in.full_name.strip(),
        phone=cust_in.phone.strip(),
        dni=cust_in.dni.strip() if cust_in.dni else None,
        email=cust_in.email.strip() if cust_in.email else None,
        notes=cust_in.notes,
        loyalty_points=0
    )
    db.add(customer)
    db.commit()
    db.refresh(customer)
    return customer

@router.put("/{customer_id}", response_model=CustomerOut)
def update_customer(
    customer_id: int,
    cust_in: CustomerUpdate,
    db: Session = Depends(get_db),
    current_user: User = Depends(require_barber_or_admin)
):
    customer = db.query(Customer).filter(Customer.id == customer_id).first()
    if not customer:
        raise HTTPException(status_code=404, detail="Cliente no encontrado")

    if cust_in.phone and cust_in.phone.strip() != customer.phone:
        handle_phone_uniqueness(
            db,
            cust_in.phone,
            exclude_customer_id=customer_id,
            reassign_phone=bool(cust_in.reassign_phone),
        )

    if cust_in.full_name is not None:
        customer.full_name = cust_in.full_name.strip()
    if cust_in.phone is not None:
        customer.phone = cust_in.phone.strip()
    if cust_in.dni is not None:
        customer.dni = cust_in.dni.strip() if cust_in.dni else None
    if cust_in.email is not None:
        customer.email = cust_in.email.strip() if cust_in.email else None
    if cust_in.notes is not None:
        customer.notes = cust_in.notes
    if cust_in.loyalty_points is not None:
        if current_user.role == "admin":
            customer.loyalty_points = max(0, cust_in.loyalty_points)

    db.commit()
    db.refresh(customer)
    return customer

@router.delete("/{customer_id}")
def delete_customer(
    customer_id: int,
    db: Session = Depends(get_db),
    admin: User = Depends(require_admin)
):
    customer = db.query(Customer).filter(Customer.id == customer_id).first()
    if not customer:
        raise HTTPException(status_code=404, detail="Cliente no encontrado")

    db.delete(customer)
    db.commit()
    return {"message": "Cliente eliminado correctamente"}
