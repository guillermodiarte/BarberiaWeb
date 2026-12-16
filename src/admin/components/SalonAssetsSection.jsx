import React, { useState, useEffect } from 'react';
import {
  Plus, Edit, Trash2, UploadCloud, Image as ImageIcon, Calendar, Hash, Layers
} from 'lucide-react';
import { api } from '../../api';
import { Modal, ConfirmDialog } from '../../components/common/Modal';

const ASSET_CATEGORIES = ['Mobiliario', 'Herramientas', 'Electrónica', 'Equipamiento', 'Otros'];

const formatAssetDate = (isoStr) => {
  if (!isoStr) return '—';
  const d = new Date(isoStr.endsWith('Z') ? isoStr : `${isoStr}Z`);
  if (Number.isNaN(d.getTime())) return isoStr.slice(0, 10);
  return d.toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: 'numeric' });
};

export const SalonAssetsSection = ({ isAdmin }) => {
  const [assets, setAssets] = useState([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');

  // Modal state
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [editingAsset, setEditingAsset] = useState(null);
  const [name, setName] = useState('');
  const [category, setCategory] = useState('Equipamiento');
  const [quantity, setQuantity] = useState(1);
  const [serialNumber, setSerialNumber] = useState('');
  const [photoUrl, setPhotoUrl] = useState('');
  const [notes, setNotes] = useState('');
  const [uploadingPhoto, setUploadingPhoto] = useState(false);
  const [modalError, setModalError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // Preview photo lightbox & Delete
  const [previewUrl, setPreviewUrl] = useState('');
  const [deleteId, setDeleteId] = useState(null);

  const loadAssets = async () => {
    setLoading(true);
    try {
      const data = await api.getSalonAssets();
      setAssets(data || []);
    } catch (err) {
      console.error('Error cargando inventario del local:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadAssets();
  }, []);

  const handleOpenCreate = () => {
    setEditingAsset(null);
    setName('');
    setCategory('Equipamiento');
    setQuantity(1);
    setSerialNumber('');
    setPhotoUrl('');
    setNotes('');
    setModalError('');
    setIsModalOpen(true);
  };

  const handleOpenEdit = (asset) => {
    setEditingAsset(asset);
    setName(asset.name || '');
    setCategory(asset.category || 'Equipamiento');
    setQuantity(asset.quantity ?? 1);
    setSerialNumber(asset.serial_number || '');
    setPhotoUrl(asset.photo_url || '');
    setNotes(asset.notes || '');
    setModalError('');
    setIsModalOpen(true);
  };

  const handlePhotoUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setUploadingPhoto(true);
    setModalError('');
    try {
      const res = await api.uploadSalonAssetPhoto(file);
      if (res?.url) setPhotoUrl(res.url);
    } catch (err) {
      setModalError(err.message || 'Error al subir la foto');
    } finally {
      setUploadingPhoto(false);
    }
  };

  const handleSave = async (e) => {
    e.preventDefault();
    if (!name.trim()) {
      setModalError('El nombre del artículo es obligatorio');
      return;
    }
    setSubmitting(true);
    setModalError('');
    try {
      const payload = {
        name: name.trim(),
        category,
        quantity: Math.max(0, parseInt(quantity, 10) || 0),
        serial_number: serialNumber.trim() || null,
        photo_url: photoUrl.trim() || null,
        notes: notes.trim() || null,
      };
      if (editingAsset) {
        await api.updateSalonAsset(editingAsset.id, payload);
      } else {
        await api.createSalonAsset(payload);
      }
      setIsModalOpen(false);
      loadAssets();
    } catch (err) {
      setModalError(err.message || 'Error al guardar artículo');
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async () => {
    if (!deleteId) return;
    try {
      await api.deleteSalonAsset(deleteId);
      setDeleteId(null);
      loadAssets();
    } catch (err) {
      alert(err.message || 'Error al eliminar artículo');
    }
  };

  const filtered = assets.filter((a) => {
    if (!search.trim()) return true;
    const q = search.toLowerCase();
    return (
      (a.name || '').toLowerCase().includes(q) ||
      (a.category || '').toLowerCase().includes(q) ||
      (a.serial_number || '').toLowerCase().includes(q)
    );
  });

  const totalUnits = assets.reduce((acc, a) => acc + (a.quantity || 0), 0);

  return (
    <div className="space-y-4">
      {/* Toolbar */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-slate-900 border border-slate-800 p-4 rounded-2xl">
        <div className="flex flex-wrap items-center gap-3 text-xs">
          <span className="px-3 py-1.5 bg-slate-950 border border-slate-800 rounded-xl text-slate-300 font-bold">
            {assets.length} registros · {totalUnits} unidades totales
          </span>
          <input
            type="text"
            placeholder="Buscar silla, cortadora, N° de serie..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="bg-slate-950 border border-slate-800 rounded-xl px-3 py-1.5 text-white text-xs w-64 focus:outline-none focus:border-amber-500"
          />
        </div>

        {isAdmin && (
          <button
            onClick={handleOpenCreate}
            className="px-4 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl text-xs transition-all shadow-lg shadow-amber-500/20 flex items-center space-x-2 shrink-0"
          >
            <Plus className="w-4 h-4 text-slate-950" />
            <span>Cargar Artículo al Inventario</span>
          </button>
        )}
      </div>

      {/* Grid of physical items */}
      {loading ? (
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-12 text-center text-slate-400 text-sm">
          Cargando inventario del local...
        </div>
      ) : filtered.length === 0 ? (
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-12 text-center text-slate-500 text-sm">
          No hay artículos cargados en el inventario del local.
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
          {filtered.map((asset) => (
            <div
              key={asset.id}
              className="bg-slate-900 border border-slate-800 rounded-2xl overflow-hidden flex flex-col justify-between shadow-lg"
            >
              <div className="p-4 flex gap-3.5">
                {asset.photo_url ? (
                  <button
                    type="button"
                    onClick={() => setPreviewUrl(asset.photo_url)}
                    className="w-20 h-20 rounded-xl overflow-hidden bg-slate-950 border border-slate-800 shrink-0 hover:opacity-90 transition-opacity"
                  >
                    <img
                      src={asset.photo_url}
                      alt={asset.name}
                      className="w-full h-full object-cover"
                    />
                  </button>
                ) : (
                  <div className="w-20 h-20 rounded-xl bg-slate-950 border border-slate-800 flex items-center justify-center shrink-0 text-slate-600">
                    <ImageIcon className="w-6 h-6" />
                  </div>
                )}

                <div className="flex-1 min-w-0 space-y-1.5">
                  <div className="flex items-start justify-between gap-2">
                    <h4 className="font-bold text-white text-sm leading-snug truncate">
                      {asset.name}
                    </h4>
                    <span className="px-2 py-0.5 rounded-lg bg-amber-500/15 text-amber-300 border border-amber-500/30 text-[11px] font-extrabold shrink-0">
                      x{asset.quantity}
                    </span>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 text-[11px]">
                    <span className="inline-flex items-center space-x-1 px-2 py-0.5 rounded-full bg-slate-800 text-slate-300 font-semibold">
                      <Layers className="w-3 h-3 text-cyan-400" />
                      <span>{asset.category}</span>
                    </span>
                    <span className="inline-flex items-center space-x-1 text-slate-400">
                      <Calendar className="w-3 h-3 text-slate-500" />
                      <span>Cargado: {formatAssetDate(asset.created_at)}</span>
                    </span>
                  </div>

                  {asset.serial_number && (
                    <div className="inline-flex items-center space-x-1 text-[11px] font-mono text-cyan-300 bg-cyan-500/10 border border-cyan-500/20 px-2 py-0.5 rounded-md">
                      <Hash className="w-3 h-3" />
                      <span>Serie: {asset.serial_number}</span>
                    </div>
                  )}

                  {asset.notes && (
                    <p className="text-[11px] text-slate-400 line-clamp-2">{asset.notes}</p>
                  )}
                </div>
              </div>

              {isAdmin && (
                <div className="px-4 py-2.5 bg-slate-950/60 border-t border-slate-800/80 flex justify-end items-center space-x-2">
                  <button
                    onClick={() => handleOpenEdit(asset)}
                    className="px-3 py-1 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-semibold inline-flex items-center space-x-1"
                  >
                    <Edit className="w-3 h-3" />
                    <span>Editar</span>
                  </button>
                  <button
                    onClick={() => setDeleteId(asset.id)}
                    className="p-1.5 text-slate-400 hover:text-rose-400 hover:bg-slate-800 rounded-lg"
                    title="Eliminar"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {/* Create / Edit Modal */}
      <Modal
        isOpen={isModalOpen}
        onClose={() => setIsModalOpen(false)}
        title={editingAsset ? 'Editar Artículo del Local' : 'Cargar Artículo al Inventario'}
        maxWidth="max-w-lg"
      >
        <form onSubmit={handleSave} className="space-y-4 text-xs">
          {modalError && (
            <div className="p-3 bg-rose-500/10 border border-rose-500/30 text-rose-400 rounded-xl">
              {modalError}
            </div>
          )}

          <div>
            <label className="block font-bold text-slate-300 mb-1">Nombre del Artículo / Equipo *</label>
            <input
              type="text"
              required
              placeholder="Ej. Sillón hidráulico, Cortadora Wahl, Juego de peines"
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block font-bold text-slate-300 mb-1">Categoría</label>
              <select
                value={category}
                onChange={(e) => setCategory(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white"
              >
                {ASSET_CATEGORIES.map((c) => (
                  <option key={c} value={c}>{c}</option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-bold text-slate-300 mb-1">Cantidad *</label>
              <input
                type="number"
                min="0"
                required
                value={quantity}
                onChange={(e) => setQuantity(e.target.value)}
                className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white font-bold"
              />
            </div>
          </div>

          <div>
            <label className="block font-bold text-slate-300 mb-1">Número de Serie (opcional)</label>
            <input
              type="text"
              placeholder="Ej. SN-449012-W"
              value={serialNumber}
              onChange={(e) => setSerialNumber(e.target.value)}
              className="w-full bg-slate-950 border border-slate-700 rounded-xl p-2.5 text-white font-mono"
            />
          </div>

          <div>
            <label className="block font-bold text-slate-300 mb-1">Foto del Artículo (opcional)</label>
            <div className="flex items-center gap-3">
              <label className="px-3.5 py-2 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-xl cursor-pointer inline-flex items-center space-x-2 border border-slate-700">
                <UploadCloud className="w-4 h-4 text-amber-400" />
                <span>{uploadingPhoto ? 'Subiendo...' : 'Subir Foto'}</span>
                <input
                  type="file"
                  accept="image/*"
                  onChange={handlePhotoUpload}
                  className="hidden"
                  disabled={uploadingPhoto}
                />
              </label>
              {photoUrl && (
                <div className="flex items-center gap-2">
                  <img src={photoUrl} alt="Vista previa" className="w-10 h-10 rounded-lg object-cover border border-slate-700" />
                  <button
                    type="button"
                    onClick={() => setPhotoUrl('')}
                    className="text-rose-400 hover:underline text-[11px]"
                  >
                    Quitar
                  </button>
                </div>
              )}
            </div>
          </div>

          <div>
            <label className="block font-bold text-slate-300 mb-1">Notas / Estado</label>
            <textarea
              rows={2}
              placeholder="Ubicación, estado, garantía o detalles..."
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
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
              disabled={submitting || uploadingPhoto}
              className="px-5 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-bold rounded-xl"
            >
              {submitting ? 'Guardando...' : editingAsset ? 'Guardar Cambios' : 'Cargar Artículo'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Photo Lightbox */}
      <Modal
        isOpen={!!previewUrl}
        onClose={() => setPreviewUrl('')}
        title="Foto del Artículo"
        maxWidth="max-w-xl"
      >
        {previewUrl && (
          <img src={previewUrl} alt="Artículo" className="w-full max-h-[70vh] object-contain rounded-xl bg-slate-950" />
        )}
      </Modal>

      {/* Delete Confirmation */}
      <ConfirmDialog
        isOpen={!!deleteId}
        onClose={() => setDeleteId(null)}
        onConfirm={handleDelete}
        title="Eliminar Artículo"
        message="¿Seguro que deseas eliminar este artículo del inventario del local?"
        isDanger={true}
        confirmText="Sí, Eliminar"
      />
    </div>
  );
};
