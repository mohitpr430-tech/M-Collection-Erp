import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import {
  LayoutDashboard, Package, FolderTree, Tags, Shapes, Upload, Users, ShieldCheck,
  Building2, Settings, History, Bell, Search, LogOut,
  Warehouse, Boxes, ScanBarcode, Menu, PanelLeftClose, PanelLeftOpen, Plus,
  Truck, ClipboardList, ShoppingCart, PackageCheck, ReceiptText, Calculator, Undo2,
  ScanBarcode as ScanIcon, ReceiptIndianRupee, HandCoins, BadgeIndianRupee, Settings2,
  FileQuestion, PackageSearch, Landmark, Sun, Moon, ChevronDown,
} from 'lucide-react';
import { useAuth } from '../../auth/AuthContext';
import { authApi } from '../../api/auth';
import { queryClient } from '../../main';
import { Drawer, toast } from '../ui';
import { BrandLogo } from '../brand/BrandLogo';

interface NavItem {
  to: string;
  label: string;
  icon: ReactNode;
  permission?: string;
  group: string;
}

/**
 * GELAX ERP App Shell (Vault Reference):
 * - Outer #202124 dark charcoal frame
 * - Fixed sidebar with independent, hidden-scrollbar vertical scrolling
 * - Rounded (#22px) bright #F5F6F3 main workspace with its own independent scroll
 */
export function AppLayout({ children }: { children: ReactNode }) {
  const { me, hasPermission } = useAuth();
  const navigate = useNavigate();
  const [search, setSearch] = useState('');
  const [notifOpen, setNotifOpen] = useState(false);
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [collapsed, setCollapsed] = useState(false);
  const [financeOpen, setFinanceOpen] = useState(true);
  const [istNow, setIstNow] = useState(() => new Date());
  const searchRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    const id = window.setInterval(() => setIstNow(new Date()), 15000);
    return () => window.clearInterval(id);
  }, []);

  const istDate = new Intl.DateTimeFormat('en-GB', {
    day: '2-digit', month: 'short', year: 'numeric', timeZone: 'Asia/Kolkata',
  }).format(istNow);
  const istTime = new Intl.DateTimeFormat('en-US', {
    hour: 'numeric', minute: '2-digit', hour12: true, timeZone: 'Asia/Kolkata',
  }).format(istNow);
  const istHour = Number(new Intl.DateTimeFormat('en-US', {
    hour: 'numeric', hour12: false, timeZone: 'Asia/Kolkata',
  }).format(istNow));
  const isDaytime = istHour >= 6 && istHour < 18;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        searchRef.current?.focus();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  const nav: NavItem[] = [
    { group: 'Menu', to: '/', label: 'Dashboard', icon: <LayoutDashboard size={17} /> },
    { group: 'Catalog', to: '/products', label: 'Products', icon: <Package size={17} />, permission: 'PRODUCT_VIEW' },
    { group: 'Catalog', to: '/categories', label: 'Categories', icon: <FolderTree size={17} />, permission: 'CATEGORY_VIEW' },
    { group: 'Catalog', to: '/brands', label: 'Brands', icon: <Tags size={17} />, permission: 'BRAND_VIEW' },
    { group: 'Catalog', to: '/attributes', label: 'Attributes', icon: <Shapes size={17} />, permission: 'ATTRIBUTE_VIEW' },
    { group: 'Catalog', to: '/import-export', label: 'Import / Export', icon: <Upload size={17} />, permission: 'IMPORT_JOB_VIEW' },
    { group: 'Warehouse & Stock', to: '/warehouse', label: 'Warehouse', icon: <Warehouse size={17} />, permission: 'WAREHOUSE_VIEW' },
    { group: 'Warehouse & Stock', to: '/inventory', label: 'Inventory', icon: <Boxes size={17} />, permission: 'INVENTORY_VIEW' },
    { group: 'Warehouse & Stock', to: '/scan', label: 'Scanner', icon: <ScanBarcode size={17} />, permission: 'BARCODE_SCAN' },
    { group: 'Procurement', to: '/suppliers', label: 'Suppliers', icon: <Truck size={17} />, permission: 'SUPPLIER_VIEW' },
    { group: 'Procurement', to: '/purchase', label: 'Procurement', icon: <ShoppingCart size={17} />, permission: 'PURCHASE_VIEW' },
    { group: 'Procurement', to: '/purchase/requisitions', label: 'Requisitions', icon: <ClipboardList size={17} />, permission: 'PURCHASE_VIEW' },
    { group: 'Procurement', to: '/purchase/orders', label: 'Purchase Orders', icon: <ShoppingCart size={17} />, permission: 'PURCHASE_VIEW' },
    { group: 'Procurement', to: '/purchase/receiving', label: 'Goods Receiving', icon: <PackageCheck size={17} />, permission: 'GRN_VIEW' },
    { group: 'Procurement', to: '/purchase/returns', label: 'Purchase Returns', icon: <Undo2 size={17} />, permission: 'PURCHASE_RETURN_VIEW' },
    { group: 'Procurement', to: '/purchase/costs', label: 'Landed Cost', icon: <Calculator size={17} />, permission: 'LANDED_COST_VIEW' },
    { group: 'Procurement', to: '/costing', label: 'Costing', icon: <ReceiptText size={17} />, permission: 'PURCHASE_COST_VIEW' },
    { group: 'Retail POS', to: '/pos', label: 'POS Billing', icon: <ScanIcon size={17} />, permission: 'POS_ACCESS' },
    { group: 'Retail POS', to: '/pos/sales', label: 'Sales History', icon: <ReceiptIndianRupee size={17} />, permission: 'POS_ACCESS' },
    { group: 'Retail POS', to: '/pos/returns', label: 'Sales Returns', icon: <Undo2 size={17} />, permission: 'POS_ACCESS' },
    { group: 'Retail POS', to: '/pos/shifts', label: 'Cash Register', icon: <HandCoins size={17} />, permission: 'POS_ACCESS' },
    { group: 'Retail POS', to: '/pos/reports', label: 'Sales Reports', icon: <BadgeIndianRupee size={17} />, permission: 'POS_ACCESS' },
    { group: 'Retail POS', to: '/pos/settings', label: 'POS Settings', icon: <Settings2 size={17} />, permission: 'POS_ACCESS' },
    { group: 'Wholesale', to: '/wholesale', label: 'Wholesale', icon: <Building2 size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/customers', label: 'Customers', icon: <Building2 size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/catalogue', label: 'Product Catalogue', icon: <Boxes size={17} />, permission: 'PURCHASE_COST_VIEW' },
    { group: 'Wholesale', to: '/wholesale/enquiries', label: 'Product Enquiries', icon: <ClipboardList size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/price-lists', label: 'Price Lists', icon: <Tags size={17} />, permission: 'PRICE_LIST_VIEW' },
    { group: 'Wholesale', to: '/wholesale/quotations', label: 'Quotations', icon: <FileQuestion size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/orders', label: 'Sales Orders', icon: <PackageSearch size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/invoices', label: 'Wholesale Invoices', icon: <ReceiptText size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/collections', label: 'Collections', icon: <Landmark size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/outstanding', label: 'Receivables', icon: <ReceiptIndianRupee size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/returns', label: 'Returns & Credit Notes', icon: <Undo2 size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Finance & Tax', to: '/finance', label: 'Finance', icon: <Calculator size={17} />, permission: 'ACCOUNTING_VIEW' },
    { group: 'Finance & Tax', to: '/finance/payroll', label: 'Employee Salary & Portal', icon: <HandCoins size={17} />, permission: 'PURCHASE_COST_VIEW' },
    { group: 'Finance & Tax', to: '/gst', label: 'GST', icon: <BadgeIndianRupee size={17} />, permission: 'GST_VIEW' },
    { group: 'General', to: '/integrations', label: 'Integrations', icon: <Landmark size={17} />, permission: 'INTEGRATION_ACCESS' },
    { group: 'General', to: '/users', label: 'Users', icon: <Users size={17} />, permission: 'USER_VIEW' },
    { group: 'General', to: '/roles', label: 'Roles', icon: <ShieldCheck size={17} />, permission: 'ROLE_VIEW' },
    { group: 'General', to: '/audit', label: 'Audit Log', icon: <History size={17} />, permission: 'AUDIT_VIEW' },
    { group: 'General', to: '/settings/company', label: 'Company', icon: <Building2 size={17} />, permission: 'COMPANY_VIEW' },
    { group: 'General', to: '/settings/system', label: 'System Settings', icon: <Settings size={17} />, permission: 'SETTINGS_VIEW' },
  ];

  const visibleNav = nav.filter((n) => !n.permission || hasPermission(n.permission));
  const groups = Array.from(new Set(visibleNav.map((n) => n.group)));

  const doLogout = async () => {
    await authApi.logout();
    queryClient.clear();
    toast('info', 'Signed out');
    navigate('/login');
  };

  const onSearch = (e: FormEvent) => {
    e.preventDefault();
    if (search.trim() && hasPermission('PRODUCT_VIEW')) {
      navigate(`/products?q=${encodeURIComponent(search.trim())}`);
    }
  };

  const sidebarW = collapsed ? 'var(--sidebar-width-collapsed)' : 'var(--sidebar-width)';

  return (
    <div className="erp-shell">
      <style>{`
        .erp-shell {
          display: flex;
          height: 100vh;
          overflow: hidden;
          background: var(--sidebar-bg);
        }
        .erp-sidebar-desktop {
          display: flex;
          flex-direction: column;
          flex-shrink: 0;
          height: 100vh;
          background: var(--sidebar-bg);
          color: #D1D5CF;
          transition: width 180ms ease;
          z-index: 40;
        }
        .erp-workspace-panel {
          flex: 1;
          min-width: 0;
          display: flex;
          flex-direction: column;
          margin: 10px 10px 10px 0;
          border-radius: 22px;
          background: var(--workspace);
          overflow: hidden;
          box-shadow: 0 10px 36px rgba(0, 0, 0, 0.30);
        }
        .erp-mobile-menu-btn { display: none !important; }
        @media (max-width: 900px) {
          .erp-shell { height: auto; min-height: 100vh; overflow: visible; background: var(--workspace); }
          .erp-sidebar-desktop { display: none !important; }
          .erp-workspace-panel { margin: 0; border-radius: 0; box-shadow: none; height: auto; min-height: 100vh; overflow: visible; }
          .erp-mobile-menu-btn { display: inline-flex !important; }
        }
      `}</style>

      {/* Fixed Sidebar with Independent Hidden-Scrollbar Scrolling */}
      <aside className="erp-sidebar-desktop" style={{ width: sidebarW }}>
        {/* Anchored Logo Header */}
        <div style={{
          display: 'flex', alignItems: 'center', justifyContent: collapsed ? 'center' : 'space-between',
          gap: 8, padding: collapsed ? '14px 10px' : '14px 16px',
          borderBottom: '1px solid rgba(255, 255, 255, 0.07)', height: 64, flexShrink: 0,
        }}>
          <Link to="/" style={{ display: 'flex', alignItems: 'center', textDecoration: 'none' }}>
            <BrandLogo dark compact={collapsed} scale={0.78} />
          </Link>
          {!collapsed && (
            <button
              aria-label="Collapse sidebar"
              onClick={() => setCollapsed(true)}
              style={{
                background: 'none', border: 'none', color: '#8A9189', cursor: 'pointer',
                display: 'flex', padding: 4, borderRadius: 6,
              }}
            >
              <PanelLeftClose size={16} />
            </button>
          )}
        </div>

        {collapsed && (
          <button
            aria-label="Expand sidebar"
            onClick={() => setCollapsed(false)}
            style={{
              background: 'none', border: 'none', color: '#8A9189', cursor: 'pointer',
              display: 'flex', justifyContent: 'center', padding: '10px 0',
              borderBottom: '1px solid rgba(255,255,255,0.07)', flexShrink: 0,
            }}
          >
            <PanelLeftOpen size={16} />
          </button>
        )}

        {/* Independent Scrollable Nav (No Visible Scrollbar) */}
        <nav
          className="no-scrollbar"
          style={{ flex: 1, minHeight: 0, padding: '12px 10px', overflowY: 'auto', overscrollBehavior: 'contain' }}
          aria-label="Primary"
        >
          {groups.map((g) => {
            const isFinGroup = g === 'Finance & Tax';
            return (
            <div key={g} style={{ marginBottom: 14 }}>
              {!collapsed && (
                isFinGroup ? (
                  <button
                    type="button"
                    onClick={() => setFinanceOpen((o) => !o)}
                    style={{
                      display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%',
                      background: 'none', border: 'none', cursor: 'pointer',
                      fontSize: 10, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.09em',
                      color: '#A8AEA7', padding: '4px 10px 6px',
                    }}
                  >
                    <span>{g}</span>
                    <ChevronDown size={13} style={{ transform: financeOpen ? 'rotate(0deg)' : 'rotate(-90deg)', transition: 'transform 150ms ease' }} />
                  </button>
                ) : (
                <div style={{
                  fontSize: 10, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.09em',
                  color: '#777D78', padding: '4px 10px 6px',
                }}>
                  {g}
                </div>
                )
              )}
              {(!isFinGroup || financeOpen || collapsed) && visibleNav.filter((n) => n.group === g).map((n) => (
                <NavLink
                  key={n.to}
                  to={n.to}
                  end={n.to === '/' || n.to === '/finance'}
                  title={collapsed ? n.label : undefined}
                  style={({ isActive }) => ({
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: collapsed ? 'center' : 'flex-start',
                    gap: 10,
                    padding: collapsed ? '9px 0' : '8px 11px',
                    margin: '2px 0',
                    borderRadius: 10,
                    fontSize: 13.5,
                    background: isActive ? 'rgba(255, 255, 255, 0.08)' : 'transparent',
                    borderLeft: !collapsed && isActive ? '3px solid #D9FF00' : '3px solid transparent',
                    color: isActive ? '#FFFFFF' : '#A8AEA7',
                    textDecoration: 'none',
                    fontWeight: isActive ? 600 : 500,
                    transition: 'background 140ms ease, color 140ms ease',
                  })}
                >
                  {({ isActive }) => (
                    <>
                      <span style={{ display: 'flex', flexShrink: 0, color: isActive ? '#D9FF00' : 'inherit' }}>{n.icon}</span>
                      {!collapsed && <span style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{n.label}</span>}
                    </>
                  )}
                </NavLink>
              ))}
            </div>
            );
          })}
        </nav>

        {/* Anchored Bottom Profile & Sign Out */}
        <div style={{ padding: 12, borderTop: '1px solid rgba(255, 255, 255, 0.08)', background: 'var(--sidebar-bg-deep)', flexShrink: 0 }}>
          {!collapsed && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 10 }}>
              <div aria-hidden style={{
                width: 30, height: 30, borderRadius: '50%',
                background: '#D9FF00', color: '#080A09',
                display: 'flex', alignItems: 'center', justifyContent: 'center',
                fontSize: 12, fontWeight: 700, flexShrink: 0,
              }}>
                {me?.fullName?.slice(0, 1).toUpperCase() ?? 'U'}
              </div>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontWeight: 600, fontSize: 13, color: '#FFFFFF', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {me?.fullName}
                </div>
                <div style={{ color: '#8A9189', fontSize: 11, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {me?.email}
                </div>
              </div>
            </div>
          )}
          <button
            onClick={doLogout}
            title="Sign out"
            style={{
              display: 'flex', alignItems: 'center', justifyContent: collapsed ? 'center' : 'flex-start',
              gap: 8, background: 'rgba(255, 255, 255, 0.06)', border: '1px solid rgba(255, 255, 255, 0.10)',
              color: '#D1D5CF', borderRadius: 8, padding: '7px 10px', width: '100%', cursor: 'pointer', fontSize: 13,
            }}
          >
            <LogOut size={15} /> {!collapsed && 'Sign out'}
          </button>
          {!collapsed && (
            <div style={{ marginTop: 8, fontSize: 10, color: '#777D78', textAlign: 'center' }}>
              Powered by Geeta Laxmi Enterprise
            </div>
          )}
        </div>
      </aside>

      {/* Rounded Bright Workspace Panel (Vault Reference) */}
      <div className="erp-workspace-panel">
        <header style={{
          height: 'var(--topbar-height)',
          background: '#FFFFFF',
          borderBottom: '1px solid var(--border)',
          display: 'flex',
          alignItems: 'center',
          gap: 12,
          padding: '0 22px',
          flexShrink: 0,
          zIndex: 30,
        }}>
          <button
            className="erp-mobile-menu-btn"
            aria-label="Toggle menu"
            onClick={() => setSidebarOpen((o) => !o)}
            style={{
              background: '#F5F6F3', border: '1px solid var(--border)',
              borderRadius: 8, cursor: 'pointer', color: '#202124', padding: 7,
            }}
          >
            <Menu size={18} />
          </button>

          <form onSubmit={onSearch} style={{ flex: 1, maxWidth: 440, position: 'relative' }} role="search">
            <Search size={15} style={{ position: 'absolute', left: 12, top: '50%', transform: 'translateY(-50%)', color: 'var(--ink-muted)' }} aria-hidden />
            <input
              ref={searchRef}
              className="input"
              placeholder="Search products, SKUs…"
              aria-label="Global search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              style={{ paddingLeft: 36, paddingRight: 16, height: 37, background: '#F5F6F3', border: '1px solid var(--border)', borderRadius: 10 }}
            />
            <span className="hide-sm" aria-hidden style={{
              position: 'absolute', right: 8, top: '50%', transform: 'translateY(-50%)',
              fontSize: 11, color: 'var(--ink-muted)', background: '#FFFFFF',
              border: '1px solid var(--border)', borderRadius: 4, padding: '1px 6px',
            }}>
              Ctrl+K
            </span>
          </form>

          <div style={{ flex: 1 }} />

          <div
            className="hide-sm"
            style={{
              display: 'inline-flex', alignItems: 'center', gap: 6,
              padding: '5px 11px', borderRadius: 999,
              background: '#F5F6F3', border: '1px solid var(--border)',
              fontSize: 12, fontWeight: 600, color: '#202124',
              fontVariantNumeric: 'tabular-nums',
            }}
            title="India Standard Time (Asia/Kolkata)"
          >
            {isDaytime ? <Sun size={14} style={{ color: '#E7A52D' }} /> : <Moon size={14} style={{ color: '#6366F1' }} />}
            <span>{istDate} · {istTime}</span>
          </div>

          {hasPermission('SETTINGS_VIEW') && (
            <Link
              to="/settings/system"
              aria-label="System settings"
              style={{
                display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
                width: 36, height: 36, borderRadius: 10, color: '#202124',
                background: '#F5F6F3', border: '1px solid var(--border)',
              }}
            >
              <Settings size={16} />
            </Link>
          )}

          <button
            aria-label="Notifications"
            onClick={() => setNotifOpen(true)}
            style={{
              display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
              width: 36, height: 36, borderRadius: 10, color: '#202124', cursor: 'pointer',
              background: '#F5F6F3', border: '1px solid var(--border)',
            }}
          >
            <Bell size={16} />
          </button>

          {hasPermission('PRODUCT_CREATE') && (
            <Link
              to="/products/new"
              className="btn btn-primary hide-sm"
              style={{ height: 36, padding: '0 14px', fontSize: 13, borderRadius: 10, textDecoration: 'none' }}
            >
              Add New Product <Plus size={15} />
            </Link>
          )}

          <Link
            to="/profile"
            aria-label="My profile"
            style={{
              display: 'flex', alignItems: 'center', gap: 8, padding: '4px 10px 4px 5px',
              borderRadius: 999, background: '#F5F6F3', border: '1px solid var(--border)',
              color: '#202124', fontSize: 13, fontWeight: 600,
            }}
          >
            <span style={{
              width: 26, height: 26, borderRadius: '50%',
              background: '#202124', color: '#D9FF00',
              display: 'grid', placeItems: 'center', fontSize: 11, fontWeight: 700,
            }}>
              {me?.fullName?.slice(0, 1).toUpperCase() ?? 'U'}
            </span>
            <span className="hide-sm">{me?.fullName?.split(' ')[0]}</span>
          </Link>
        </header>

        {/* Independent Main Content Scrolling */}
        <main className="page-enter" style={{
          flex: 1,
          minHeight: 0,
          overflowY: 'auto',
          overscrollBehavior: 'contain',
          padding: '22px clamp(14px, 3vw, 28px)',
        }}>
          <div style={{ maxWidth: 'var(--content-max)', width: '100%', margin: '0 auto' }}>
            {children}
          </div>
        </main>
      </div>

      {/* Mobile Navigation Drawer */}
      <Drawer open={sidebarOpen} title="GELAX ERP Navigation" onClose={() => setSidebarOpen(false)}>
        <nav className="no-scrollbar" aria-label="Primary" style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
          {visibleNav.map((n) => (
            <NavLink
              key={n.to}
              to={n.to}
              end={n.to === '/'}
              onClick={() => setSidebarOpen(false)}
              style={({ isActive }) => ({
                display: 'flex', alignItems: 'center', gap: 10, padding: '10px 12px',
                borderRadius: 8, textDecoration: 'none', fontWeight: 600,
                background: isActive ? '#202124' : 'transparent',
                color: isActive ? '#D9FF00' : '#202124',
              })}
            >
              {n.icon} {n.label}
            </NavLink>
          ))}
        </nav>
      </Drawer>

      {/* Notifications Drawer */}
      <Drawer open={notifOpen} title="Notifications" onClose={() => setNotifOpen(false)}>
        <p style={{ color: 'var(--ink-secondary)', lineHeight: 1.65 }}>
          Operational alerts (low stock, pending approvals, sync errors) appear in their respective modules.
        </p>
        <p style={{ color: 'var(--ink-secondary)', lineHeight: 1.65, marginTop: 12 }}>
          All master-data and financial changes are recorded in the immutable{' '}
          <Link to="/audit" onClick={() => setNotifOpen(false)}>Audit Log</Link>.
        </p>
      </Drawer>
    </div>
  );
}
