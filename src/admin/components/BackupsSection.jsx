import React, { useState, useEffect, useRef } from 'react';
import {
  Database, Image as ImageIcon, Download, Upload, Trash2, RefreshCw,
  CheckCircle2, AlertTriangle, Clock, HardDrive, Loader2
} from 'lucide-react';
import { api } from '../../api';
import { ConfirmDialog } from '../../components/common/Modal';

const formatBytes = (bytes) => {
  if (!bytes) return '0 B';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
};

export default function BackupsSection() {
  const [loading, setLoading] = useState(true);
  const [autoEnabled, setAutoEnabled] = useState(true);
  const [dbBackups, setDbBackups] = useState([]);
  const [mediaBackups, setMediaBackups] = useState([]);
  const [busyAction, setBusyAction] = useState('');
  const [statusMsg, setStatusMsg] = useState(null); // { type: 'success' | 'error', text }

  // Restore confirmation state
  const [pendingDbFile, setPendingDbFile] = useState(null);
  const [pendingMediaFile, setPendingMediaFile] = useState(null);
  const dbFileInputRef = useRef(null);
  const mediaFileInputRef = useRef(null);

  const loadBackups = async () => {
    setLoading(true);
    try {
      const data = await api.getBackups();
      setAutoEnabled(data.auto_backup_enabled !== false);
      setDbBackups(data.db_backups || []);
      setMediaBackups(data.media_backups || []);
    } catch (err) {
      setStatusMsg({ type: 'error', text: err.message || 'Error cargando backups' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadBackups();
  }, []);

  const handleToggleAuto = async () => {
    const next = !autoEnabled;
    setBusyAction('toggle_auto');
    try {
      await api.updateSetting('auto_backup_enabled', next ? 'true' : 'false');
      setAutoEnabled(next);
      setStatusMsg({
        type: 'success',
        text: next
          ? 'Backup automático diario activado (se conservan los últimos 7 días).'
          : 'Backup automático diario desactivado.',
      });
    } catch (err) {
      setStatusMsg({ type: 'error', text: err.message || 'Error al cambiar configuración' });
    } finally {
      setBusyAction('');
    }
  };

  const handleCreateDbBackup = async () => {
    setBusyAction('create_db');
    setStatusMsg(null);
    try {
      const res = await api.createDbBackup();
      setStatusMsg({ type: 'success', text: res.message || 'Backup de base de datos creado.' });
      await loadBackups();
    } catch (err) {
      setStatusMsg({ type: 'error', text: err.message || 'Error al crear backup de base de datos' });
    } finally {
      setBusyAction('');
    }
  };

  const handleCreateMediaBackup = async () => {
    setBusyAction('create_media');
    setStatusMsg(null);
    try {
      const res = await api.createMediaBackup();
      setStatusMsg({ type: 'success', text: res.message || 'Backup de galería creado.' });
      await loadBackups();
    } catch (err) {
      setStatusMsg({ type: 'error', text: err.message || 'Error al crear backup de galería' });
    } finally {
      setBusyAction('');
    }
  };

  const handleConfirmRestoreDb = async () => {
    if (!pendingDbFile) return;
    setBusyAction('restore_db');
    setStatusMsg(null);
    try {
      const res = await api.restoreDbBackup(pendingDbFile);
      setStatusMsg({ type: 'success', text: res.message || 'Base de datos restaurada correctamente.' });
      setPendingDbFile(null);
      if (dbFileInputRef.current) dbFileInputRef.current.value = '';
      await loadBackups();
    } catch (err) {
      setStatusMsg({ type: 'error', text: err.message || 'Error al restaurar la base de datos' });
      setPendingDbFile(null);
    } finally {
      setBusyAction('');
    }
  };

  const handleConfirmRestoreMedia = async () => {
    if (!pendingMediaFile) return;
    setBusyAction('restore_media');
    setStatusMsg(null);
    try {
      const res = await api.restoreMediaBackup(pendingMediaFile);
      setStatusMsg({ type: 'success', text: res.message || 'Imágenes de galería restauradas correctamente.' });
      setPendingMediaFile(null);
      if (mediaFileInputRef.current) mediaFileInputRef.current.value = '';
      await loadBackups();
    } catch (err) {
      setStatusMsg({ type: 'error', text: err.message || 'Error al restaurar imágenes' });
      setPendingMediaFile(null);
    } finally {
      setBusyAction('');
    }
  };

  const handleDelete = async (kind, filename) => {
    setBusyAction(`del_${filename}`);
    try {
      await api.deleteBackup(kind, filename);
      await loadBackups();
    } catch (err) {
      setStatusMsg({ type: 'error', text: err.message || 'Error al eliminar backup' });
    } finally {
      setBusyAction('');
    }
  };

  return (
    <div className="space-y-6">
      {statusMsg && (
        <div
          className={`p-3.5 rounded-xl border text-xs flex items-center space-x-2 ${
            statusMsg.type === 'success'
              ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-300'
              : 'bg-rose-500/10 border-rose-500/30 text-rose-300'
          }`}
        >
          {statusMsg.type === 'success' ? (
            <CheckCircle2 className="w-4 h-4 shrink-0" />
          ) : (
            <AlertTriangle className="w-4 h-4 shrink-0" />
          )}
          <span>{statusMsg.text}</span>
        </div>
      )}

      {/* Auto-Backup Toggle Card */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="space-y-1">
          <div className="flex items-center space-x-2">
            <Clock className="w-4 h-4 text-amber-400" />
            <h3 className="text-sm font-bold text-white">Backup Automático Diario (Retención: 7 días)</h3>
          </div>
          <p className="text-xs text-slate-400 leading-relaxed max-w-2xl">
            Crea automáticamente un respaldo diario de toda la base de datos en el servidor. Los backups automáticos con más de 7 días se eliminan solos para no ocupar espacio extra.
          </p>
        </div>

        <button
          type="button"
          disabled={busyAction === 'toggle_auto'}
          onClick={handleToggleAuto}
          className={`px-4 py-2 rounded-xl text-xs font-extrabold transition-all shrink-0 ${
            autoEnabled
              ? 'bg-emerald-500 text-slate-950 shadow-lg shadow-emerald-500/20'
              : 'bg-slate-800 text-slate-300 border border-slate-700'
          }`}
        >
          {autoEnabled ? '✓ Automático Activado' : 'Automático Desactivado'}
        </button>
      </div>

      {/* Grid: Database Backup & Media Backup */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Base de Datos */}
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center space-x-2">
              <Database className="w-5 h-5 text-cyan-400" />
              <div>
                <h3 className="text-sm font-bold text-white">Base de Datos Completa (.db)</h3>
                <p className="text-[11px] text-slate-400">Usuarios, cortes, clientes, ventas, caja y configuración</p>
              </div>
            </div>
            <button
              type="button"
              onClick={loadBackups}
              className="p-2 bg-slate-800 hover:bg-slate-700 text-slate-300 rounded-lg"
              title="Actualizar lista"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            </button>
          </div>

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              disabled={!!busyAction}
              onClick={handleCreateDbBackup}
              className="px-3.5 py-2 bg-cyan-500 hover:bg-cyan-600 text-slate-950 font-extrabold rounded-xl text-xs flex items-center space-x-1.5 disabled:opacity-50"
            >
              {busyAction === 'create_db' ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <HardDrive className="w-3.5 h-3.5" />}
              <span>Crear Backup Manual</span>
            </button>

            <button
              type="button"
              disabled={!!busyAction}
              onClick={() => api.downloadDbBackup('')}
              className="px-3.5 py-2 bg-slate-800 hover:bg-slate-700 text-white font-bold rounded-xl text-xs flex items-center space-x-1.5 border border-slate-700"
            >
              <Download className="w-3.5 h-3.5 text-amber-400" />
              <span>Descargar BD Actual</span>
            </button>

            <label className="px-3.5 py-2 bg-rose-950/50 hover:bg-rose-900/60 text-rose-300 font-bold rounded-xl text-xs flex items-center space-x-1.5 border border-rose-500/40 cursor-pointer">
              <Upload className="w-3.5 h-3.5" />
              <span>Importar y Sobrescribir BD</span>
              <input
                ref={dbFileInputRef}
                type="file"
                accept=".db,.sqlite,.sqlite3"
                className="hidden"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) setPendingDbFile(f);
                }}
              />
            </label>
          </div>

          {/* Lista de backups DB en el servidor */}
          <div className="border-t border-slate-800 pt-3 space-y-2 max-h-64 overflow-y-auto">
            <span className="text-[11px] font-bold text-slate-400 uppercase tracking-wider block">
              Backups guardados en el servidor ({dbBackups.length})
            </span>
            {dbBackups.length === 0 ? (
              <p className="text-xs text-slate-500 py-3">No hay backups de base de datos guardados todavía.</p>
            ) : (
              dbBackups.map((b) => (
                <div
                  key={b.filename}
                  className="flex items-center justify-between p-2.5 bg-slate-950 border border-slate-800 rounded-xl text-xs"
                >
                  <div className="min-w-0 pr-2">
                    <div className="flex items-center space-x-1.5">
                      <span
                        className={`px-1.5 py-0.5 rounded text-[9px] font-bold uppercase ${
                          b.kind === 'auto'
                            ? 'bg-emerald-500/15 text-emerald-300'
                            : 'bg-cyan-500/15 text-cyan-300'
                        }`}
                      >
                        {b.kind === 'auto' ? 'Auto' : 'Manual'}
                      </span>
                      <span className="font-mono text-white truncate">{b.filename}</span>
                    </div>
                    <span className="text-[10px] text-slate-500 block mt-0.5">
                      {new Date(b.created_at).toLocaleString('es-AR')} · {formatBytes(b.size_bytes)}
                    </span>
                  </div>
                  <div className="flex items-center space-x-1 shrink-0">
                    <button
                      type="button"
                      onClick={() => api.downloadDbBackup(b.filename)}
                      className="p-1.5 bg-slate-800 hover:bg-slate-700 text-amber-400 rounded-lg"
                      title="Descargar"
                    >
                      <Download className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => handleDelete('db', b.filename)}
                      className="p-1.5 bg-rose-950/40 hover:bg-rose-900/60 text-rose-400 rounded-lg"
                      title="Eliminar"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>

        {/* Galería & Imágenes */}
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-4">
          <div className="flex items-center space-x-2">
            <ImageIcon className="w-5 h-5 text-amber-400" />
            <div>
              <h3 className="text-sm font-bold text-white">Imágenes de Galería y Medios (.zip)</h3>
              <p className="text-[11px] text-slate-400">Fotos de galería, banners, equipo, logos y comprobantes</p>
            </div>
          </div>

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              disabled={!!busyAction}
              onClick={handleCreateMediaBackup}
              className="px-3.5 py-2 bg-amber-500 hover:bg-amber-600 text-slate-950 font-extrabold rounded-xl text-xs flex items-center space-x-1.5 disabled:opacity-50"
            >
              {busyAction === 'create_media' ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <HardDrive className="w-3.5 h-3.5" />}
              <span>Crear Backup Galería</span>
            </button>

            <button
              type="button"
              disabled={!!busyAction}
              onClick={() => api.downloadMediaBackup('')}
              className="px-3.5 py-2 bg-slate-800 hover:bg-slate-700 text-white font-bold rounded-xl text-xs flex items-center space-x-1.5 border border-slate-700"
            >
              <Download className="w-3.5 h-3.5 text-amber-400" />
              <span>Descargar Imágenes (.zip)</span>
            </button>

            <label className="px-3.5 py-2 bg-rose-950/50 hover:bg-rose-900/60 text-rose-300 font-bold rounded-xl text-xs flex items-center space-x-1.5 border border-rose-500/40 cursor-pointer">
              <Upload className="w-3.5 h-3.5" />
              <span>Importar y Sobrescribir (.zip)</span>
              <input
                ref={mediaFileInputRef}
                type="file"
                accept=".zip"
                className="hidden"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) setPendingMediaFile(f);
                }}
              />
            </label>
          </div>

          {/* Lista de backups Media en el servidor */}
          <div className="border-t border-slate-800 pt-3 space-y-2 max-h-64 overflow-y-auto">
            <span className="text-[11px] font-bold text-slate-400 uppercase tracking-wider block">
              Backups de galería en el servidor ({mediaBackups.length})
            </span>
            {mediaBackups.length === 0 ? (
              <p className="text-xs text-slate-500 py-3">No hay backups de galería guardados todavía.</p>
            ) : (
              mediaBackups.map((b) => (
                <div
                  key={b.filename}
                  className="flex items-center justify-between p-2.5 bg-slate-950 border border-slate-800 rounded-xl text-xs"
                >
                  <div className="min-w-0 pr-2">
                    <span className="font-mono text-white truncate block">{b.filename}</span>
                    <span className="text-[10px] text-slate-500 block mt-0.5">
                      {new Date(b.created_at).toLocaleString('es-AR')} · {formatBytes(b.size_bytes)}
                    </span>
                  </div>
                  <div className="flex items-center space-x-1 shrink-0">
                    <button
                      type="button"
                      onClick={() => api.downloadMediaBackup(b.filename)}
                      className="p-1.5 bg-slate-800 hover:bg-slate-700 text-amber-400 rounded-lg"
                      title="Descargar"
                    >
                      <Download className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => handleDelete('media', b.filename)}
                      className="p-1.5 bg-rose-950/40 hover:bg-rose-900/60 text-rose-400 rounded-lg"
                      title="Eliminar"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      </div>

      {/* Confirmación de sobrescritura de Base de Datos */}
      <ConfirmDialog
        isOpen={!!pendingDbFile}
        onClose={() => {
          setPendingDbFile(null);
          if (dbFileInputRef.current) dbFileInputRef.current.value = '';
        }}
        onConfirm={handleConfirmRestoreDb}
        title="Sobrescribir Base de Datos Completa"
        message={`¿Estás seguro de importar "${pendingDbFile?.name}"? Se sobrescribirá TODA la base de datos actual (usuarios, cortes, clientes, ventas, caja y configuración). Se guardará una copia previa automática por seguridad.`}
        isDanger={true}
        confirmText={busyAction === 'restore_db' ? 'Restaurando...' : 'Sí, Sobrescribir Todo'}
      />

      {/* Confirmación de sobrescritura de Galería/Imágenes */}
      <ConfirmDialog
        isOpen={!!pendingMediaFile}
        onClose={() => {
          setPendingMediaFile(null);
          if (mediaFileInputRef.current) mediaFileInputRef.current.value = '';
        }}
        onConfirm={handleConfirmRestoreMedia}
        title="Sobrescribir Imágenes de Galería"
        message={`¿Estás seguro de importar "${pendingMediaFile?.name}"? Se reemplazarán todas las imágenes actuales de galería y medios con el contenido de este ZIP.`}
        isDanger={true}
        confirmText={busyAction === 'restore_media' ? 'Restaurando...' : 'Sí, Sobrescribir Imágenes'}
      />
    </div>
  );
}
