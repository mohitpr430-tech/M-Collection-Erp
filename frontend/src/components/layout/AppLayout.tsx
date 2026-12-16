import { useState, type ReactNode } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import {
  LayoutDashboard, Package, FolderTree, Tags, Shapes, Upload, Users, ShieldCheck,
  Building2, Settings, History, Bell, Search, LogOut, UserCircle,
  Warehouse, Boxes, ScanBarcode,
  Truck, ClipboardList, ShoppingCart, PackageCheck, ReceiptText, Calculator, Undo2,
  ScanBarcode as ScanIcon, ReceiptIndianRupee, HandCoins, BadgeIndianRupee, Settings2,
  FileQuestion, PackageSearch, Landmark,
} from 'lucide-react';
import { useAuth } from '../../auth/AuthContext';
import { authApi } from '../../api/auth';
import { queryClient } from '../../main';
import { Drawer, toast } from '../ui';

/** App shell: navy sidebar (approved mockup reference), topbar, content area. */
export function AppLayout({ children }: { children: ReactNode }) {
  const { me, hasPermission } = useAuth();
  const navigate = useNavigate();
  const [search, setSearch] = useState('');
  const [notifOpen, setNotifOpen] = useState(false);
  const [sidebarOpen, setSidebarOpen] = useState(false);

  const nav: { to: string; label: string; icon: ReactNode; permission?: string }[] = [
    { to: '/', label: 'Dashboard', icon: <LayoutDashboard size={17} /> },
    { to: '/products', label: 'Products', icon: <Package size={17} />, permission: 'PRODUCT_VIEW' },
    { to: '/categories', label: 'Categories', icon: <FolderTree size={17} />, permission: 'CATEGORY_VIEW' },
    { to: '/brands', label: 'Brands', icon: <Tags size={17} />, permission: 'BRAND_VIEW' },
    { to: '/attributes', label: 'Attributes', icon: <Shapes size={17} />, permission: 'ATTRIBUTE_VIEW' },
    { to: '/import-export', label: 'Import / Export', icon: <Upload size={17} />, permission: 'IMPORT_JOB_VIEW' },
    { to: '/warehouse', label: 'Warehouse', icon: <Warehouse size={17} />, permission: 'WAREHOUSE_VIEW' },
    { to: '/inventory', label: 'Inventory', icon: <Boxes size={17} />, permission: 'INVENTORY_VIEW' },
    { to: '/scan', label: 'Scanner', icon: <ScanBarcode size={17} />, permission: 'BARCODE_SCAN' },
    { to: '/suppliers', label: 'Suppliers', icon: <Truck size={17} />, permission: 'SUPPLIER_VIEW' },
    { to: '/purchase', label: 'Procurement', icon: <ShoppingCart size={17} />, permission: 'PURCHASE_VIEW' },
    { to: '/purchase/requisitions', label: 'Requisitions', icon: <ClipboardList size={17} />, permission: 'PURCHASE_VIEW' },
    { to: '/purchase/orders', label: 'Purchase Orders', icon: <ShoppingCart size={17} />, permission: 'PURCHASE_VIEW' },
    { to: '/purchase/receiving', label: 'Goods Receiving', icon: <PackageCheck size={17} />, permission: 'GRN_VIEW' },
    { to: '/purchase/returns', label: 'Purchase Returns', icon: <Undo2 size={17} />, permission: 'PURCHASE_RETURN_VIEW' },
    { to: '/purchase/costs', label: 'Landed Cost', icon: <Calculator size={17} />, permission: 'LANDED_COST_VIEW' },
    { to: '/costing', label: 'Costing', icon: <ReceiptText size={17} />, permission: 'PURCHASE_COST_VIEW' },
    { to: '/pos', label: 'POS Billing', icon: <ScanIcon size={17} />, permission: 'POS_ACCESS' },
    { to: '/pos/sales', label: 'Sales History', icon: <ReceiptIndianRupee size={17} />, permission: 'POS_ACCESS' },
    { to: '/pos/returns', label: 'Sales Returns', icon: <Undo2 size={17} />, permission: 'POS_ACCESS' },
    { to: '/pos/shifts', label: 'Cash Register', icon: <HandCoins size={17} />, permission: 'POS_ACCESS' },
    { to: '/pos/reports', label: 'Sales Reports', icon: <BadgeIndianRupee size={17} />, permission: 'POS_ACCESS' },
    { to: '/pos/settings', label: 'POS Settings', icon: <Settings2 size={17} />, permission: 'POS_ACCESS' },
    { to: '/wholesale', label: 'Wholesale', icon: <Building2 size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/wholesale/customers', label: 'Customers', icon: <Building2 size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/wholesale/price-lists', label: 'Price Lists', icon: <Tags size={17} />, permission: 'PRICE_LIST_VIEW' },
    { to: '/wholesale/quotations', label: 'Quotations', icon: <FileQuestion size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/wholesale/orders', label: 'Sales Orders', icon: <PackageSearch size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/wholesale/invoices', label: 'Wholesale Invoices', icon: <ReceiptText size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/wholesale/collections', label: 'Collections', icon: <Landmark size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/wholesale/outstanding', label: 'Receivables', icon: <ReceiptIndianRupee size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/wholesale/returns', label: 'Returns & Credit Notes', icon: <Undo2 size={17} />, permission: 'WHOLESALE_ACCESS' },
    { to: '/integrations', label: 'Integrations', icon: <Landmark size={17} />, permission: 'INTEGRATION_ACCESS' },
    { to: '/finance', label: 'Finance', icon: <Calculator size={17} />, permission: 'ACCOUNTING_VIEW' },
    { to: '/gst', label: 'GST', icon: <BadgeIndianRupee size={17} />, permission: 'GST_VIEW' },
    { to: '/users', label: 'Users', icon: <Users size={17} />, permission: 'USER_VIEW' },
    { to: '/roles', label: 'Roles', icon: <ShieldCheck size={17} />, permission: 'ROLE_VIEW' },
    { to: '/audit', label: 'Audit Log', icon: <History size={17} />, permission: 'AUDIT_VIEW' },
    { to: '/settings/company', label: 'Company', icon: <Building2 size={17} />, permission: 'COMPANY_VIEW' },
    { to: '/settings/system', label: 'System Settings', icon: <Settings size={17} />, permission: 'SETTINGS_VIEW' },
  ];

  const doLogout = async () => {
    await authApi.logout();
    queryClient.clear();
    toast('info', 'Signed out');
    navigate('/login');
  };

  const onSearch = (e: React.FormEvent) => {
    e.preventDefault();
    if (search.trim() && hasPermission('PRODUCT_VIEW')) {
      navigate(`/products?q=${encodeURIComponent(search.trim())}`);
    }
  };

  return (
    <div style={{ display: 'flex', minHeight: '100vh', background: 'var(--workspace)' }}>
      {/* sidebar */}
      <aside className={sidebarOpen ? 'sidebar open' : 'sidebar'} style={{
        width: 'var(--sidebar-width)', background: 'var(--navy)', color: '#e7eef8',
        display: 'flex', flexDirection: 'column', flexShrink: 0,
        position: 'sticky', top: 0, height: '100vh', overflowY: 'auto',
      }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '16px 16px 14px', borderBottom: '1px solid rgba(255,255,255,0.08)' }}>
          <div aria-hidden style={{
            width: 34, height: 34, borderRadius: 'var(--radius-md)', background: 'var(--blue)',
            color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', fontWeight: 800, fontSize: 17,
          }}>M</div>
          <div>
            <div style={{ fontWeight: 700, fontSize: 'var(--text-md)', letterSpacing: '0.02em' }}>M COLLECTION</div>
            <div style={{ fontSize: 'var(--text-xs)', color: '#9fb3cc', letterSpacing: '0.24em' }}>ERP</div>
          </div>
        </div>
        <nav style={{ flex: 1, padding: '10px 8px' }} aria-label="Primary">
          {nav.filter((n) => !n.permission || hasPermission(n.permission)).map((n) => (
            <NavLink key={n.to} to={n.to} end={n.to === '/'}
              onClick={() => setSidebarOpen(false)}
              style={({ isActive }) => ({
                display: 'flex', alignItems: 'center', gap: 10, padding: '9px 12px', margin: '2px 0',
                borderRadius: 'var(--radius-md)', fontSize: 'var(--text-md)',
                background: isActive ? 'var(--blue)' : 'transparent',
                color: isActive ? '#fff' : '#c9d7ea', textDecoration: 'none', fontWeight: isActive ? 600 : 500,
              })}>
              {n.icon}
              {n.label}
            </NavLink>
          ))}
        </nav>
        <div style={{ padding: 12, borderTop: '1px solid rgba(255,255,255,0.08)', fontSize: 'var(--text-sm)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 8 }}>
            <div aria-hidden style={{ width: 30, height: 30, borderRadius: '50%', background: 'var(--blue)', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 12, fontWeight: 700 }}>
              {me?.fullName?.slice(0, 1).toUpperCase() ?? 'U'}
            </div>
            <div style={{ minWidth: 0 }}>
              <div style={{ fontWeight: 600, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{me?.fullName}</div>
              <div style={{ color: '#9fb3cc', fontSize: 'var(--text-xs)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{me?.email}</div>
            </div>
          </div>
          <button onClick={doLogout} style={{
            display: 'flex', alignItems: 'center', gap: 8, background: 'rgba(255,255,255,0.06)',
            color: '#c9d7ea', border: 'none', borderRadius: 'var(--radius-md)', padding: '7px 10px',
            width: '100%', cursor: 'pointer', fontSize: 'var(--text-sm)',
          }}>
            <LogOut size={15} /> Sign out
          </button>
        </div>
      </aside>

      {/* main column */}
      <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column' }}>
        <header style={{
          height: 'var(--topbar-height)', background: 'var(--surface)', borderBottom: '1px solid var(--border)',
          display: 'flex', alignItems: 'center', gap: 12, padding: '0 20px', position: 'sticky', top: 0, zIndex: 50,
        }}>
          <button className="hide-lg" aria-label="Toggle menu" onClick={() => setSidebarOpen((o) => !o)}
            style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--ink-secondary)', display: 'none', padding: 4 }}>
            ☰
          </button>
          <form onSubmit={onSearch} style={{ flex: 1, maxWidth: 520, position: 'relative' }} role="search">
            <Search size={15} style={{ position: 'absolute', left: 10, top: 9, color: 'var(--ink-muted)' }} aria-hidden />
            <input className="input" placeholder="Search products, SKUs…  (global search)"
              aria-label="Global search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              style={{ paddingLeft: 32, height: 36 }} />
          </form>
          <div style={{ flex: 1 }} />
          <button aria-label="Notifications" onClick={() => setNotifOpen(true)}
            style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--ink-secondary)', display: 'flex', padding: 6, position: 'relative' }}>
            <Bell size={18} />
          </button>
          <Link to="/profile" aria-label="My profile" style={{ display: 'flex', alignItems: 'center', gap: 8, color: 'var(--ink-secondary)', fontSize: 'var(--text-sm)', fontWeight: 600 }}>
            <UserCircle size={18} /> {me?.fullName?.split(' ')[0]}
          </Link>
        </header>
        <main style={{ padding: '20px clamp(12px, 3vw, 28px)', maxWidth: 'var(--content-max)', width: '100%', margin: '0 auto', flex: 1 }}>
          {children}
        </main>
      </div>

      {/* mobile sidebar drawer */}
      <Drawer open={sidebarOpen} title="Navigation" onClose={() => setSidebarOpen(false)}>
        <nav style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
          {nav.filter((n) => !n.permission || hasPermission(n.permission)).map((n) => (
            <NavLink key={n.to} to={n.to} end={n.to === '/'} onClick={() => setSidebarOpen(false)}
              style={{ padding: 10, borderRadius: 'var(--radius-md)', textDecoration: 'none', color: 'var(--navy)', fontWeight: 600 }}>
              {n.label}
            </NavLink>
          ))}
        </nav>
      </Drawer>

      {/* CORE-003 notifications: honest Phase-1 state */}
      <Drawer open={notifOpen} title="Notifications" onClose={() => setNotifOpen(false)}>
        <p style={{ color: 'var(--ink-secondary)', lineHeight: 1.6 }}>
          Phase 1 has no event sources that raise notifications yet — inventory alerts,
          low-stock and order events activate with Phase 2 (Inventory &amp; Warehouse).
        </p>
        <p style={{ color: 'var(--ink-secondary)', lineHeight: 1.6, marginTop: 10 }}>
          All configuration and master-data changes made in Phase 1 are recorded in the
          immutable audit log, which authorized users can review under <Link to="/audit">Audit Log</Link>.
        </p>
      </Drawer>
    </div>
  );
}
