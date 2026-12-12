import os
import io
import shutil
import sqlite3
import tempfile
import zipfile
from datetime import datetime, date
from typing import List, Dict, Any, Optional
from fastapi import APIRouter, Depends, HTTPException, UploadFile, File, Query
from fastapi.responses import FileResponse, StreamingResponse
from sqlalchemy.orm import Session
from backend.app.database import get_db, DATABASE_URL, engine, Base
from backend.app.models import SystemSetting, User
from backend.app.auth import require_admin

router = APIRouter(prefix="/api/backups", tags=["Backups y Restauración"])

MAX_AUTO_BACKUPS = 7


def get_sqlite_db_path() -> str:
    url = DATABASE_URL or "sqlite:///./barbershop.db"
    if url.startswith("sqlite:////"):
        return "/" + url[len("sqlite:////"):]
    if url.startswith("sqlite:///"):
        return url[len("sqlite:///"):]
    raise HTTPException(status_code=400, detail="El backup automático de archivo solo está soportado para SQLite.")


def get_uploads_dir() -> str:
    base_dir = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    path = os.getenv("UPLOADS_DIR", os.path.join(base_dir, "uploads"))
    os.makedirs(path, exist_ok=True)
    return path


def get_backup_dirs() -> Dict[str, str]:
    db_path = get_sqlite_db_path()
    parent = os.path.dirname(os.path.abspath(db_path))
    root = os.path.join(parent, "backups")
    db_dir = os.path.join(root, "db")
    media_dir = os.path.join(root, "media")
    os.makedirs(db_dir, exist_ok=True)
    os.makedirs(media_dir, exist_ok=True)
    return {"root": root, "db": db_dir, "media": media_dir}


def _sqlite_hot_backup(src_path: str, dst_path: str) -> None:
    if not os.path.exists(src_path):
        raise FileNotFoundError(f"No se encontró la base de datos en {src_path}")
    src_conn = sqlite3.connect(src_path)
    dst_conn = sqlite3.connect(dst_path)
    try:
        src_conn.backup(dst_conn)
    finally:
        dst_conn.close()
        src_conn.close()


def cleanup_old_auto_backups(db_dir: str, keep: int = MAX_AUTO_BACKUPS) -> int:
    auto_files = [
        f for f in os.listdir(db_dir)
        if f.startswith("db_auto_") and f.endswith(".db")
    ]
    auto_files.sort(reverse=True)  # YYYY-MM-DD ordena lexicográficamente del más nuevo al más viejo
    removed = 0
    for old_f in auto_files[keep:]:
        try:
            os.remove(os.path.join(db_dir, old_f))
            removed += 1
        except OSError:
            pass
    return removed


def run_auto_db_backup(db: Session) -> Optional[str]:
    """Ejecuta el backup automático diario de la DB y conserva solo los últimos 7 días."""
    setting = db.query(SystemSetting).filter(SystemSetting.key == "auto_backup_enabled").first()
    enabled = (setting.value.lower() == "true") if (setting and setting.value is not None) else True
    if not enabled:
        return None

    dirs = get_backup_dirs()
    today_str = date.today().strftime("%Y-%m-%d")
    target_name = f"db_auto_{today_str}.db"
    target_path = os.path.join(dirs["db"], target_name)

    if not os.path.exists(target_path):
        _sqlite_hot_backup(get_sqlite_db_path(), target_path)

    cleanup_old_auto_backups(dirs["db"], keep=MAX_AUTO_BACKUPS)
    return target_name


def _list_dir_backups(folder: str, ext: str) -> List[Dict[str, Any]]:
    if not os.path.exists(folder):
        return []
    items = []
    for fname in os.listdir(folder):
        if not fname.endswith(ext):
            continue
        fpath = os.path.join(folder, fname)
        if not os.path.isfile(fpath):
            continue
        stat = os.stat(fpath)
        items.append({
            "filename": fname,
            "size_bytes": stat.st_size,
            "created_at": datetime.fromtimestamp(stat.st_mtime).isoformat(),
            "kind": "auto" if "_auto_" in fname else "manual",
        })
    items.sort(key=lambda x: x["created_at"], reverse=True)
    return items


def _zip_uploads_to_file(zip_path: str, uploads_dir: str) -> int:
    count = 0
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as zf:
        for root, _, files in os.walk(uploads_dir):
            for fname in files:
                if fname == ".gitkeep":
                    continue
                full_path = os.path.join(root, fname)
                rel_path = os.path.relpath(full_path, uploads_dir)
                zf.write(full_path, rel_path)
                count += 1
    return count


@router.get("")
def list_backups(
    db: Session = Depends(get_db),
    admin: User = Depends(require_admin),
):
    dirs = get_backup_dirs()
    setting = db.query(SystemSetting).filter(SystemSetting.key == "auto_backup_enabled").first()
    auto_enabled = (setting.value.lower() == "true") if (setting and setting.value is not None) else True
    return {
        "auto_backup_enabled": auto_enabled,
        "retention_days": MAX_AUTO_BACKUPS,
        "db_backups": _list_dir_backups(dirs["db"], ".db"),
        "media_backups": _list_dir_backups(dirs["media"], ".zip"),
    }


@router.post("/db")
def create_manual_db_backup(
    admin: User = Depends(require_admin),
):
    dirs = get_backup_dirs()
    stamp = datetime.now().strftime("%Y-%m-%d_%H%M%S")
    fname = f"db_manual_{stamp}.db"
    dst = os.path.join(dirs["db"], fname)
    _sqlite_hot_backup(get_sqlite_db_path(), dst)
    return {
        "message": "Backup manual de base de datos creado exitosamente",
        "filename": fname,
        "size_bytes": os.path.getsize(dst),
    }


@router.get("/db/download")
def download_db_backup(
    filename: Optional[str] = Query(None),
    admin: User = Depends(require_admin),
):
    dirs = get_backup_dirs()
    if filename:
        safe_name = os.path.basename(filename)
        fpath = os.path.join(dirs["db"], safe_name)
        if not os.path.exists(fpath):
            raise HTTPException(status_code=404, detail="Backup no encontrado")
        return FileResponse(fpath, filename=safe_name, media_type="application/octet-stream")

    # Generar snapshot temporal al vuelo
    tmp = tempfile.NamedTemporaryFile(delete=False, suffix=".db")
    tmp.close()
    _sqlite_hot_backup(get_sqlite_db_path(), tmp.name)
    with open(tmp.name, "rb") as f:
        data = f.read()
    os.remove(tmp.name)

    dl_name = f"barbershop_db_{datetime.now().strftime('%Y-%m-%d_%H%M%S')}.db"
    return StreamingResponse(
        io.BytesIO(data),
        media_type="application/octet-stream",
        headers={"Content-Disposition": f'attachment; filename="{dl_name}"'},
    )


@router.post("/media")
def create_manual_media_backup(
    admin: User = Depends(require_admin),
):
    dirs = get_backup_dirs()
    uploads_dir = get_uploads_dir()
    stamp = datetime.now().strftime("%Y-%m-%d_%H%M%S")
    fname = f"media_manual_{stamp}.zip"
    dst = os.path.join(dirs["media"], fname)
    files_count = _zip_uploads_to_file(dst, uploads_dir)
    return {
        "message": f"Backup de galería e imágenes creado ({files_count} archivos)",
        "filename": fname,
        "files_count": files_count,
        "size_bytes": os.path.getsize(dst),
    }


@router.get("/media/download")
def download_media_backup(
    filename: Optional[str] = Query(None),
    admin: User = Depends(require_admin),
):
    dirs = get_backup_dirs()
    if filename:
        safe_name = os.path.basename(filename)
        fpath = os.path.join(dirs["media"], safe_name)
        if not os.path.exists(fpath):
            raise HTTPException(status_code=404, detail="Backup de imágenes no encontrado")
        return FileResponse(fpath, filename=safe_name, media_type="application/zip")

    uploads_dir = get_uploads_dir()
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as zf:
        for root, _, files in os.walk(uploads_dir):
            for fname in files:
                if fname == ".gitkeep":
                    continue
                full_path = os.path.join(root, fname)
                rel_path = os.path.relpath(full_path, uploads_dir)
                zf.write(full_path, rel_path)
    buf.seek(0)
    dl_name = f"barbershop_galeria_{datetime.now().strftime('%Y-%m-%d_%H%M%S')}.zip"
    return StreamingResponse(
        buf,
        media_type="application/zip",
        headers={"Content-Disposition": f'attachment; filename="{dl_name}"'},
    )


@router.delete("/{kind}/{filename}")
def delete_backup_file(
    kind: str,
    filename: str,
    admin: User = Depends(require_admin),
):
    if kind not in ("db", "media"):
        raise HTTPException(status_code=400, detail="Tipo de backup inválido")
    dirs = get_backup_dirs()
    safe_name = os.path.basename(filename)
    fpath = os.path.join(dirs[kind], safe_name)
    if not os.path.exists(fpath):
        raise HTTPException(status_code=404, detail="Archivo de backup no encontrado")
    os.remove(fpath)
    return {"message": "Backup eliminado"}


@router.post("/db/restore")
async def restore_db_backup(
    file: UploadFile = File(...),
    admin: User = Depends(require_admin),
):
    content = await file.read()
    if not content.startswith(b"SQLite format 3\x00"):
        raise HTTPException(status_code=400, detail="El archivo subido no es una base de datos SQLite válida (.db).")

    tmp = tempfile.NamedTemporaryFile(delete=False, suffix=".db")
    try:
        tmp.write(content)
        tmp.close()

        # Verificar integridad del archivo subido
        check_conn = sqlite3.connect(tmp.name)
        try:
            res = check_conn.execute("PRAGMA integrity_check").fetchone()
            if not res or res[0] != "ok":
                raise HTTPException(status_code=400, detail="El archivo de base de datos está dañado (integrity_check falló).")
        finally:
            check_conn.close()

        db_path = get_sqlite_db_path()
        dirs = get_backup_dirs()

        # Guardar snapshot de seguridad previo a sobrescribir
        safety_path = os.path.join(dirs["db"], f"db_pre_restore_{datetime.now().strftime('%Y-%m-%d_%H%M%S')}.db")
        if os.path.exists(db_path):
            _sqlite_hot_backup(db_path, safety_path)

        engine.dispose()
        _sqlite_hot_backup(tmp.name, db_path)
        Base.metadata.create_all(bind=engine)
    finally:
        if os.path.exists(tmp.name):
            os.remove(tmp.name)

    return {"message": "Base de datos restaurada y sobrescrita correctamente."}


@router.post("/media/restore")
async def restore_media_backup(
    file: UploadFile = File(...),
    admin: User = Depends(require_admin),
):
    content = await file.read()
    buf = io.BytesIO(content)
    if not zipfile.is_zipfile(buf):
        raise HTTPException(status_code=400, detail="El archivo subido no es un ZIP válido.")

    uploads_dir = os.path.realpath(get_uploads_dir())
    buf.seek(0)
    with zipfile.ZipFile(buf, "r") as zf:
        # Validar que no haya path traversal (zip-slip)
        for member in zf.namelist():
            if member.endswith("/"):
                continue
            target_path = os.path.realpath(os.path.join(uploads_dir, member))
            if not target_path.startswith(uploads_dir + os.sep):
                raise HTTPException(status_code=400, detail="El archivo ZIP contiene rutas inválidas.")

        # Limpiar archivos actuales de uploads (conservando .gitkeep y carpetas base)
        for root, _, files in os.walk(uploads_dir):
            for fname in files:
                if fname == ".gitkeep":
                    continue
                try:
                    os.remove(os.path.join(root, fname))
                except OSError:
                    pass

        restored_count = 0
        for member in zf.infolist():
            if member.is_dir():
                continue
            target_path = os.path.realpath(os.path.join(uploads_dir, member.filename))
            os.makedirs(os.path.dirname(target_path), exist_ok=True)
            with zf.open(member, "r") as src, open(target_path, "wb") as dst:
                shutil.copyfileobj(src, dst)
            restored_count += 1

    return {"message": f"Galería e imágenes restauradas correctamente ({restored_count} archivos)."}
