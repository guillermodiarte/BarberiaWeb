import React from 'react';
import { AlertTriangle, UserPlus, Phone, Loader2 } from 'lucide-react';

export default function PhoneConflictModal({
  conflict,
  loading = false,
  onReassign,
  onEditPhone,
}) {
  if (!conflict) return null;

  const existing = conflict.existingCustomer || {};

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm z-[70] flex items-center justify-center p-4">
      <div className="bg-slate-900 border border-amber-500/40 rounded-2xl w-full max-w-md shadow-2xl overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        <div className="p-5 border-b border-slate-800 flex items-start space-x-3 bg-amber-500/10">
          <div className="p-2 bg-amber-500/20 rounded-xl shrink-0">
            <AlertTriangle className="w-5 h-5 text-amber-400" />
          </div>
          <div>
            <h3 className="text-base font-bold text-white">
              Número de teléfono ya registrado
            </h3>
            <p className="text-xs text-slate-300 mt-1 leading-relaxed">
              El número <strong className="text-amber-300 font-mono">{existing.phone}</strong> ya pertenece al cliente{' '}
              <strong className="text-white">{existing.full_name}</strong>
              {typeof existing.loyalty_points === 'number' ? ` (${existing.loyalty_points} pts)` : ''}.
            </p>
          </div>
        </div>

        <div className="p-5 space-y-4">
          <p className="text-xs text-slate-400 leading-relaxed">
            Si este número ahora pertenece a otra persona, podés crear el nuevo cliente y quitarle el teléfono al anterior
            (el cliente anterior <strong className="text-slate-200">no se elimina</strong> y conserva sus puntos; en su próximo corte se le pedirá un nuevo número).
            O podés volver para corregir el número.
          </p>

          <div className="space-y-2.5">
            <button
              type="button"
              disabled={loading}
              onClick={onReassign}
              className="w-full py-2.5 px-4 bg-amber-500 hover:bg-amber-600 disabled:opacity-50 text-slate-950 font-extrabold rounded-xl text-xs flex items-center justify-center space-x-2 transition-all shadow-lg shadow-amber-500/20"
            >
              {loading ? (
                <Loader2 className="w-4 h-4 animate-spin" />
              ) : (
                <UserPlus className="w-4 h-4" />
              )}
              <span>Crear nuevo cliente y quitar teléfono al anterior</span>
            </button>

            <button
              type="button"
              disabled={loading}
              onClick={onEditPhone}
              className="w-full py-2.5 px-4 bg-slate-800 hover:bg-slate-700 disabled:opacity-50 text-slate-200 font-bold rounded-xl text-xs flex items-center justify-center space-x-2 border border-slate-700 transition-all"
            >
              <Phone className="w-4 h-4 text-slate-400" />
              <span>Volver a escribir el número</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
