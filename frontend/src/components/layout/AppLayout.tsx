import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import {
  LayoutDashboard, Package, FolderTree, Tags, Shapes, Upload, Users, ShieldCheck,
  Building2, Settings, History, Bell, Search, LogOut,
  Warehouse, Boxes, ScanBarcode, Menu, PanelLeftClose, PanelLeftOpen,
  Truck, ClipboardList, ShoppingCart, PackageCheck, ReceiptText, Calculator, Undo2,
  ScanBarcode as ScanIcon, ReceiptIndianRupee, HandCoins, BadgeIndianRupee, Settings2,
  FileQuestion, PackageSearch, Landmark,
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

/** Enterprise Black Glassmorphism App Shell */
export function AppLayout({ children }: { children: ReactNode }) {
  const { me, hasPermission } = useAuth();
  const navigate = useNavigate();
  const [search, setSearch] = useState('');
  const [notifOpen, setNotifOpen] = useState(false);
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [collapsed, setCollapsed] = useState(false);
  const searchRef = useRef<HTMLInputElement | null>(null);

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
    { group: 'Overview', to: '/', label: 'Dashboard', icon: <LayoutDashboard size={17} /> },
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
    { group: 'Wholesale', to: '/wholesale/price-lists', label: 'Price Lists', icon: <Tags size={17} />, permission: 'PRICE_LIST_VIEW' },
    { group: 'Wholesale', to: '/wholesale/quotations', label: 'Quotations', icon: <FileQuestion size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/orders', label: 'Sales Orders', icon: <PackageSearch size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/invoices', label: 'Wholesale Invoices', icon: <ReceiptText size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/collections', label: 'Collections', icon: <Landmark size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/outstanding', label: 'Receivables', icon: <ReceiptIndianRupee size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Wholesale', to: '/wholesale/returns', label: 'Returns & Credit Notes', icon: <Undo2 size={17} />, permission: 'WHOLESALE_ACCESS' },
    { group: 'Finance & Tax', to: '/finance', label: 'Finance', icon: <Calculator size={17} />, permission: 'ACCOUNTING_VIEW' },
    { group: 'Finance & Tax', to: '/gst', label: 'GST', icon: <BadgeIndianRupee size={17} />, permission: 'GST_VIEW' },
    { group: 'System & Admin', to: '/integrations', label: 'Integrations', icon: <Landmark size={17} />, permission: 'INTEGRATION_ACCESS' },
    { group: 'System & Admin', to: '/users', label: 'Users', icon: <Users size={17} />, permission: 'USER_VIEW' },
    { group: 'System & Admin', to: '/roles', label: 'Roles', icon: <ShieldCheck size={17} />, permission: 'ROLE_VIEW' },
    { group: 'System & Admin', to: '/audit', label: 'Audit Log', icon: <History size={17} />, permission: 'AUDIT_VIEW' },
    { group: 'System & Admin', to: '/settings/company', label: 'Company', icon: <Building2 size={17} />, permission: 'COMPANY_VIEW' },
    { group: 'System & Admin', to: '/settings/system', label: 'System Settings', icon: <Settings size={17} />, permission: 'SETTINGS_VIEW' },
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
    <div style={{ display: 'flex', minHeight: '100vh', background: 'var(--bg-primary)' }}>
      <style>{`
        .erp-sidebar-desktop { display: flex; }
        .erp-mobile-menu-btn { display: none !important; }
        @media (max-width: 900px) {
          .erp-sidebar-desktop { display: none !important; }
          .erp-mobile-menu-btn { display: inline-flex !important; }
        }
      `}</style>

      {/* Desktop Sidebar */}
      <aside className="erp-sidebar-desktop" style={{
        width: sidebarW,
        background: 'var(--bg-sidebar)',
        borderRight: '1px solid var(--border)',
        color: '#A8B7C8',
        flexDirection: 'column',
        flexShrink: 0,
        position: 'sticky',
        top: 0,
        height: '100vh',
        transition: 'width 180ms ease',
        zIndex: 40,
      }}>
        <div style={{
          display: 'flex', alignItems: 'center', justifyContent: collapsed ? 'center' : 'space-between',
          gap: 8, padding: collapsed ? '14px 10px' : '14px 14px',
          borderBottom: '1px solid var(--border)', height: 'var(--topbar-height)',
        }}>
          <Link to="/" style={{ display: 'flex', alignItems: 'center', textDecoration: 'none' }}>
            <BrandLogo size={32} compact={collapsed} />
          </Link>
          {!collapsed && (
            <button
              aria-label="Collapse sidebar"
              onClick={() => setCollapsed(true)}
              style={{
                background: 'none', border: 'none', color: '#718096', cursor: 'pointer',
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
              background: 'none', border: 'none', color: '#718096', cursor: 'pointer',
              display: 'flex', justifyContent: 'center', padding: '10px 0', borderBottom: '1px solid var(--border)',
            }}
          >
            <PanelLeftOpen size={16} />
          </button>
        )}

        <nav style={{ flex: 1, padding: '10px 10px', overflowY: 'auto' }} aria-label="Primary">
          {groups.map((g) => (
            <div key={g} style={{ marginBottom: 14 }}>
              {!collapsed && (
                <div style={{
                  fontSize: 10, fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.09em',
                  color: '#5A697E', padding: '4px 10px 6px',
                }}>
                  {g}
                </div>
              )}
              {visibleNav.filter((n) => n.group === g).map((n) => (
                <NavLink
                  key={n.to}
                  to={n.to}
                  end={n.to === '/'}
                  title={collapsed ? n.label : undefined}
                  style={({ isActive }) => ({
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: collapsed ? 'center' : 'flex-start',
                    gap: 10,
                    padding: collapsed ? '9px 0' : '8px 11px',
                    margin: '2px 0',
                    borderRadius: 8,
                    fontSize: 13.5,
                    background: isActive ? 'linear-gradient(90deg, #1769FF 0%, #238BFF 100%)' : 'transparent',
                    boxShadow: isActive ? '0 4px 14px rgba(23, 105, 255, 0.30)' : 'none',
                    color: isActive ? '#FFFFFF' : '#A8B7C8',
                    textDecoration: 'none',
                    fontWeight: isActive ? 600 : 500,
                    transition: 'background 140ms ease, color 140ms ease',
                  })}
                >
                  <span style={{ display: 'flex', flexShrink: 0 }}>{n.icon}</span>
                  {!collapsed && <span style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{n.label}</span>}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>

        <div style={{ padding: 12, borderTop: '1px solid var(--border)' }}>
          {!collapsed && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 10, fontSize: 11, color: '#10B981' }}>
              <span style={{ width: 7, height: 7, borderRadius: '50%', background: '#10B981', boxShadow: '0 0 8px #10B981' }} />
              System Online
            </div>
          )}
          {!collapsed && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 10 }}>
              <div aria-hidden style={{
                width: 30, height: 30, borderRadius: '50%',
                background: 'linear-gradient(135deg, #1769FF, #38BDF8)',
                color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center',
                fontSize: 12, fontWeight: 700, flexShrink: 0,
              }}>
                {me?.fullName?.slice(0, 1).toUpperCase() ?? 'U'}
              </div>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontWeight: 600, fontSize: 13, color: '#F8FAFC', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                  {me?.fullName}
                </div>
                <div style={{ color: '#718096', fontSize: 11, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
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
              gap: 8, background: 'rgba(148, 163, 184, 0.08)', border: '1px solid var(--border)',
              color: '#A8B7C8', borderRadius: 8, padding: '7px 10px', width: '100%', cursor: 'pointer', fontSize: 13,
            }}
          >
            <LogOut size={15} /> {!collapsed && 'Sign out'}
          </button>
        </div>
      </aside>

      {/* Main Workspace */}
      <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column' }}>
        <header style={{
          height: 'var(--topbar-height)',
          background: 'rgba(9, 13, 20, 0.82)',
          backdropFilter: 'blur(16px)',
          WebkitBackdropFilter: 'blur(16px)',
          borderBottom: '1px solid var(--border)',
          display: 'flex',
          alignItems: 'center',
          gap: 12,
          padding: '0 22px',
          position: 'sticky',
          top: 0,
          zIndex: 50,
        }}>
          <button
            className="erp-mobile-menu-btn"
            aria-label="Toggle menu"
            onClick={() => setSidebarOpen((o) => !o)}
            style={{
              background: 'rgba(17, 26, 41, 0.8)', border: '1px solid var(--border)',
              borderRadius: 8, cursor: 'pointer', color: '#F8FAFC', padding: 7,
            }}
          >
            <Menu size={18} />
          </button>

          <form onSubmit={onSearch} style={{ flex: 1, maxWidth: 460, position: 'relative' }} role="search">
            <Search size={15} style={{ position: 'absolute', left: 12, top: '50%', transform: 'translateY(-50%)', color: '#718096' }} aria-hidden />
            <input
              ref={searchRef}
              className="input"
              placeholder="Search products, SKUs…"
              aria-label="Global search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              style={{ paddingLeft: 36, paddingRight: 60, height: 36, background: 'rgba(13, 20, 32, 0.78)' }}
            />
            <span aria-hidden style={{
              position: 'absolute', right: 8, top: '50%', transform: 'translateY(-50%)',
              fontSize: 11, color: '#718096', background: 'rgba(148, 163, 184, 0.1)',
              border: '1px solid var(--border)', borderRadius: 4, padding: '1px 6px',
            }}>
              Ctrl+K
            </span>
          </form>

          <div style={{ flex: 1 }} />

          {hasPermission('SETTINGS_VIEW') && (
            <Link
              to="/settings/system"
              aria-label="System settings"
              style={{
                display: 'inline-flex', alignItems: 'center', justifyContent: 'center',
                width: 34, height: 34, borderRadius: 8, color: '#A8B7C8',
                background: 'rgba(17, 26, 41, 0.7)', border: '1px solid var(--border)',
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
              width: 34, height: 34, borderRadius: 8, color: '#A8B7C8', cursor: 'pointer',
              background: 'rgba(17, 26, 41, 0.7)', border: '1px solid var(--border)',
            }}
          >
            <Bell size={16} />
          </button>

          <Link
            to="/profile"
            aria-label="My profile"
            style={{
              display: 'flex', alignItems: 'center', gap: 9, padding: '4px 10px 4px 5px',
              borderRadius: 999, background: 'rgba(17, 26, 41, 0.75)', border: '1px solid var(--border)',
              color: '#F8FAFC', fontSize: 13, fontWeight: 500,
            }}
          >
            <span style={{
              width: 26, height: 26, borderRadius: '50%',
              background: 'linear-gradient(135deg, #1769FF, #38BDF8)',
              display: 'grid', placeItems: 'center', fontSize: 11, fontWeight: 700, color: '#fff',
            }}>
              {me?.fullName?.slice(0, 1).toUpperCase() ?? 'U'}
            </span>
            <span className="hide-sm">{me?.fullName?.split(' ')[0]}</span>
          </Link>
        </header>

        <main className="page-enter" style={{
          padding: '22px clamp(14px, 3vw, 28px)',
          maxWidth: 'var(--content-max)',
          width: '100%',
          margin: '0 auto',
          flex: 1,
        }}>
          {children}
        </main>
      </div>

      {/* Mobile Navigation Drawer */}
      <Drawer open={sidebarOpen} title="Navigation" onClose={() => setSidebarOpen(false)}>
        <nav style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
          {visibleNav.map((n) => (
            <NavLink
              key={n.to}
              to={n.to}
              end={n.to === '/'}
              onClick={() => setSidebarOpen(false)}
              style={({ isActive }) => ({
                display: 'flex', alignItems: 'center', gap: 10, padding: '10px 12px',
                borderRadius: 8, textDecoration: 'none', fontWeight: 500,
                background: isActive ? 'var(--blue-soft)' : 'transparent',
                color: isActive ? '#38BDF8' : '#F8FAFC',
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
