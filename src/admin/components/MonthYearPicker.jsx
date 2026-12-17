import React, { useState, useRef, useEffect } from 'react';
import { Calendar, ChevronLeft, ChevronRight } from 'lucide-react';

const MONTHS_SHORT = [
  'Ene', 'Feb', 'Mar', 'Abr', 'May', 'Jun',
  'Jul', 'Ago', 'Sep', 'Oct', 'Nov', 'Dic',
];

const MONTHS_FULL = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

/**
 * Selector desplegable de Mes y Año (sin días).
 * value: string 'YYYY-MM'
 * onChange: (newVal: 'YYYY-MM') => void
 */
export const MonthYearPicker = ({ value, onChange, align = 'right' }) => {
  const [open, setOpen] = useState(false);
  const parts = (value || '').split('-').map(Number);
  const selectedYear = parts[0] || new Date().getFullYear();
  const selectedMonth = parts[1] || new Date().getMonth() + 1;

  const [viewYear, setViewYear] = useState(selectedYear);
  const containerRef = useRef(null);

  useEffect(() => {
    setViewYear(selectedYear);
  }, [selectedYear, open]);

  useEffect(() => {
    if (!open) return;
    const handleClickOutside = (e) => {
      if (containerRef.current && !containerRef.current.contains(e.target)) {
        setOpen(false);
      }
    };
    const handleKey = (e) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKey);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKey);
    };
  }, [open]);

  const handleSelectMonth = (monthIdx) => {
    const mm = String(monthIdx + 1).padStart(2, '0');
    onChange(`${viewYear}-${mm}`);
    setOpen(false);
  };

  const handleGoCurrentMonth = () => {
    const now = new Date();
    const y = now.getFullYear();
    const mm = String(now.getMonth() + 1).padStart(2, '0');
    onChange(`${y}-${mm}`);
    setOpen(false);
  };

  const label = `${MONTHS_FULL[selectedMonth - 1] || ''} ${selectedYear}`;

  return (
    <div className="relative" ref={containerRef}>
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        className="flex items-center space-x-2 px-3 py-1.5 text-xs font-bold text-amber-400 hover:text-amber-300 hover:bg-slate-800/80 rounded-lg transition-colors cursor-pointer whitespace-nowrap"
        title="Elegir mes y año"
      >
        <Calendar className="w-3.5 h-3.5 shrink-0" />
        <span>{label}</span>
      </button>

      {open && (
        <div
          className={`absolute top-full mt-2 z-50 w-64 bg-slate-900 border border-amber-500/30 rounded-2xl shadow-2xl p-3.5 space-y-3 ${
            align === 'left' ? 'left-0' : 'right-0'
          }`}
        >
          {/* Year navigation */}
          <div className="flex items-center justify-between bg-slate-950 border border-slate-800 rounded-xl px-2 py-1.5">
            <button
              type="button"
              onClick={() => setViewYear((y) => y - 1)}
              className="p-1 text-slate-400 hover:text-white hover:bg-slate-800 rounded-lg"
              title="Año anterior"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            <span className="text-sm font-extrabold text-white font-heading">{viewYear}</span>
            <button
              type="button"
              onClick={() => setViewYear((y) => y + 1)}
              className="p-1 text-slate-400 hover:text-white hover:bg-slate-800 rounded-lg"
              title="Año siguiente"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>

          {/* 12 Months Grid */}
          <div className="grid grid-cols-3 gap-1.5">
            {MONTHS_SHORT.map((mName, idx) => {
              const isSelected = viewYear === selectedYear && idx + 1 === selectedMonth;
              return (
                <button
                  key={mName}
                  type="button"
                  onClick={() => handleSelectMonth(idx)}
                  className={`py-2 rounded-xl text-xs font-bold transition-all ${
                    isSelected
                      ? 'bg-amber-500 text-slate-950 shadow-md shadow-amber-500/20'
                      : 'bg-slate-950 text-slate-300 hover:bg-slate-800 hover:text-white border border-slate-800/80'
                  }`}
                >
                  {mName}
                </button>
              );
            })}
          </div>

          <button
            type="button"
            onClick={handleGoCurrentMonth}
            className="w-full py-1.5 text-[11px] font-bold text-cyan-400 hover:text-cyan-300 bg-slate-950 hover:bg-slate-800 border border-slate-800 rounded-xl transition-colors"
          >
            Ir al mes actual
          </button>
        </div>
      )}
    </div>
  );
};
