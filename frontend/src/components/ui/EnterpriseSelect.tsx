import {
  Children, isValidElement, useEffect, useMemo, useRef, useState,
  type ChangeEvent, type KeyboardEvent, type ReactElement, type ReactNode, type SelectHTMLAttributes,
} from 'react';
import { createPortal } from 'react-dom';
import { Check, ChevronDown, Search } from 'lucide-react';

interface OptionItem {
  value: string;
  label: string;
  disabled?: boolean;
  group?: string;
}

function extractOptions(children: ReactNode, group?: string): OptionItem[] {
  const out: OptionItem[] = [];
  Children.forEach(children, (child) => {
    if (!child) return;
    if (Array.isArray(child)) {
      out.push(...extractOptions(child, group));
      return;
    }
    if (isValidElement(child)) {
      const el = child as ReactElement<any>;
      if (el.type === 'option') {
        const val = el.props.value !== undefined ? String(el.props.value) : String(el.props.children ?? '');
        const label = typeof el.props.children === 'string' || typeof el.props.children === 'number'
          ? String(el.props.children)
          : Children.toArray(el.props.children).map((c) => (typeof c === 'string' || typeof c === 'number' ? String(c) : '')).join('');
        out.push({ value: val, label: label || val, disabled: Boolean(el.props.disabled), group });
      } else if (el.type === 'optgroup') {
        out.push(...extractOptions(el.props.children, String(el.props.label ?? '')));
      } else if (el.props?.children) {
        out.push(...extractOptions(el.props.children, group));
      }
    }
  });
  return out;
}

export interface EnterpriseSelectProps extends Omit<SelectHTMLAttributes<HTMLSelectElement>, 'children'> {
  invalid?: boolean;
  searchable?: boolean;
  children?: ReactNode;
}

export function EnterpriseSelect({
  invalid,
  searchable,
  children,
  value,
  defaultValue,
  onChange,
  disabled,
  className,
  style,
  id,
  name,
  required,
  'aria-label': ariaLabel,
}: EnterpriseSelectProps) {
  const options = useMemo(() => extractOptions(children), [children]);
  const isControlled = value !== undefined;
  const [internalVal, setInternalVal] = useState<string>(() =>
    defaultValue !== undefined ? String(defaultValue) : (options[0]?.value ?? '')
  );
  const currentVal = isControlled ? String(value ?? '') : internalVal;
  const selectedOption = options.find((o) => o.value === currentVal) ?? options[0];

  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [hiIdx, setHiIdx] = useState(0);
  const [coords, setCoords] = useState<{ top: number; left: number; width: number; flip: boolean }>({
    top: 0, left: 0, width: 220, flip: false,
  });

  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);
  const searchRef = useRef<HTMLInputElement>(null);

  const showSearch = searchable ?? options.length > 6;
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return options;
    return options.filter((o) => o.label.toLowerCase().includes(q));
  }, [options, query]);

  const updatePosition = () => {
    const rect = triggerRef.current?.getBoundingClientRect();
    if (!rect) return;
    const spaceBelow = window.innerHeight - rect.bottom;
    const flip = spaceBelow < 240 && rect.top > spaceBelow;
    setCoords({
      top: flip ? rect.top - 6 : rect.bottom + 6,
      left: Math.min(rect.left, Math.max(8, window.innerWidth - rect.width - 8)),
      width: Math.max(rect.width, 180),
      flip,
    });
  };

  useEffect(() => {
    if (!open) return;
    updatePosition();
    const selIdx = Math.max(0, filtered.findIndex((o) => o.value === currentVal));
    setHiIdx(selIdx);
    if (showSearch) {
      window.setTimeout(() => searchRef.current?.focus(), 10);
    }
    const onDocClick = (e: MouseEvent) => {
      if (triggerRef.current?.contains(e.target as Node) || menuRef.current?.contains(e.target as Node)) return;
      setOpen(false);
    };
    const onScrollOrResize = () => updatePosition();
    document.addEventListener('mousedown', onDocClick);
    window.addEventListener('resize', onScrollOrResize);
    window.addEventListener('scroll', onScrollOrResize, true);
    return () => {
      document.removeEventListener('mousedown', onDocClick);
      window.removeEventListener('resize', onScrollOrResize);
      window.removeEventListener('scroll', onScrollOrResize, true);
    };
  }, [open]);

  const selectValue = (opt: OptionItem) => {
    if (opt.disabled) return;
    if (!isControlled) setInternalVal(opt.value);
    if (onChange) {
      const synthetic = {
        target: { value: opt.value, name: name ?? '', id: id ?? '' },
        currentTarget: { value: opt.value, name: name ?? '', id: id ?? '' },
      } as unknown as ChangeEvent<HTMLSelectElement>;
      onChange(synthetic);
    }
    setOpen(false);
    setQuery('');
    triggerRef.current?.focus();
  };

  const handleKeyDown = (e: KeyboardEvent) => {
    if (disabled) return;
    if (!open) {
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Enter' || e.key === ' ') {
        e.preventDefault();
        setOpen(true);
      }
      return;
    }
    if (e.key === 'Escape') {
      e.preventDefault();
      setOpen(false);
      triggerRef.current?.focus();
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      setHiIdx((i) => Math.min(filtered.length - 1, i + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setHiIdx((i) => Math.max(0, i - 1));
    } else if (e.key === 'Enter') {
      e.preventDefault();
      const target = filtered[hiIdx];
      if (target) selectValue(target);
    }
  };

  return (
    <div style={{ position: 'relative', width: style?.width ?? '100%', ...style }}>
      {/* Hidden native input for HTML5 required validation compatibility */}
      {required && (
        <input
          tabIndex={-1}
          aria-hidden="true"
          value={currentVal}
          onChange={() => {}}
          required
          style={{ position: 'absolute', opacity: 0, pointerEvents: 'none', height: 0, width: 0 }}
        />
      )}
      <button
        ref={triggerRef}
        id={id}
        type="button"
        disabled={disabled}
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-label={ariaLabel}
        onClick={() => !disabled && setOpen((o) => !o)}
        onKeyDown={handleKeyDown}
        className={`select ${invalid ? 'invalid' : ''} ${className ?? ''}`}
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 8,
          width: '100%',
          minHeight: 37,
          padding: '7px 11px',
          borderRadius: 10,
          border: open ? '1.5px solid #202124' : invalid ? '1.5px solid var(--danger)' : '1px solid var(--border-strong)',
          background: disabled ? '#F5F6F3' : '#FFFFFF',
          color: selectedOption ? '#202124' : 'var(--ink-muted)',
          fontSize: 'var(--text-md)',
          fontWeight: 500,
          textAlign: 'left',
          cursor: disabled ? 'not-allowed' : 'pointer',
          boxShadow: open ? '0 0 0 3px rgba(32, 33, 36, 0.08)' : '0 1px 2px rgba(16, 24, 40, 0.04)',
          transition: 'border-color 140ms ease, box-shadow 140ms ease',
        }}
      >
        <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', flex: 1 }}>
          {selectedOption?.label ?? '— Select —'}
        </span>
        <ChevronDown
          size={15}
          style={{
            flexShrink: 0,
            color: '#777D78',
            transform: open ? 'rotate(180deg)' : 'rotate(0deg)',
            transition: 'transform 160ms ease',
          }}
        />
      </button>

      {open && createPortal(
        <div
          ref={menuRef}
          role="listbox"
          onKeyDown={handleKeyDown}
          style={{
            position: 'fixed',
            top: coords.flip ? undefined : coords.top,
            bottom: coords.flip ? window.innerHeight - coords.top : undefined,
            left: coords.left,
            width: coords.width,
            zIndex: 9999,
            background: '#FFFFFF',
            border: '1px solid var(--border-strong)',
            borderRadius: 12,
            boxShadow: '0 12px 32px rgba(16, 24, 40, 0.14)',
            padding: 6,
            maxHeight: 290,
            display: 'flex',
            flexDirection: 'column',
            gap: 4,
          }}
        >
          {showSearch && (
            <div style={{ position: 'relative', padding: '2px 2px 4px' }}>
              <Search size={14} style={{ position: 'absolute', left: 10, top: 11, color: '#777D78' }} />
              <input
                ref={searchRef}
                value={query}
                onChange={(e) => { setQuery(e.target.value); setHiIdx(0); }}
                placeholder="Search…"
                style={{
                  width: '100%',
                  height: 32,
                  padding: '4px 10px 4px 30px',
                  borderRadius: 8,
                  border: '1px solid var(--border)',
                  background: '#F5F6F3',
                  fontSize: 13,
                  outline: 'none',
                }}
              />
            </div>
          )}
          <div style={{ overflowY: 'auto', display: 'grid', gap: 2 }}>
            {filtered.length === 0 ? (
              <div style={{ padding: '10px 12px', fontSize: 12.5, color: '#777D78', textAlign: 'center' }}>
                No matching options
              </div>
            ) : filtered.map((opt, idx) => {
              const isSelected = opt.value === currentVal;
              const isHi = idx === hiIdx;
              return (
                <button
                  key={`${opt.value}-${idx}`}
                  type="button"
                  role="option"
                  aria-selected={isSelected}
                  disabled={opt.disabled}
                  onMouseEnter={() => setHiIdx(idx)}
                  onClick={() => selectValue(opt)}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    gap: 8,
                    width: '100%',
                    padding: '8px 10px',
                    borderRadius: 8,
                    border: 'none',
                    background: isSelected ? '#202124' : isHi ? '#F5F6F3' : 'transparent',
                    color: isSelected ? '#FFFFFF' : opt.disabled ? '#A8AEA7' : '#202124',
                    fontWeight: isSelected ? 600 : 500,
                    fontSize: 13,
                    textAlign: 'left',
                    cursor: opt.disabled ? 'not-allowed' : 'pointer',
                    transition: 'background 100ms ease',
                  }}
                >
                  <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{opt.label}</span>
                  {isSelected && <Check size={14} style={{ color: '#D9FF00', flexShrink: 0 }} />}
                </button>
              );
            })}
          </div>
        </div>,
        document.body
      )}
    </div>
  );
}
