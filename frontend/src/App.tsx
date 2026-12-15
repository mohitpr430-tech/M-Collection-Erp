import { Navigate, Route, Routes, useLocation, useParams } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import { AppLayout } from './components/layout/AppLayout';
import { Spinner } from './components/ui';
import { LoginPage } from './pages/auth/LoginPage';
import { ForgotPasswordPage } from './pages/auth/ForgotPasswordPage';
import { ResetPasswordPage } from './pages/auth/ResetPasswordPage';
import { DashboardPage } from './pages/dashboard/DashboardPage';
import { ProductListPage } from './pages/products/ProductListPage';
import { ProductFormPage } from './pages/products/ProductFormPage';
import { ProductDetailPage } from './pages/products/ProductDetailPage';
import { CategoryPage } from './pages/catalog/CategoryPage';
import { BrandPage } from './pages/catalog/BrandPage';
import { AttributePage } from './pages/catalog/AttributePage';
import { ImportExportPage } from './pages/products/ImportExportPage';
import { UserListPage } from './pages/users/UserListPage';
import { UserFormPage } from './pages/users/UserFormPage';
import { RolePage } from './pages/users/RolePage';
import { CompanySettingsPage } from './pages/settings/CompanySettingsPage';
import { SystemSettingsPage } from './pages/settings/SystemSettingsPage';
import { ProfilePage } from './pages/profile/ProfilePage';
import { AuditPage } from './pages/audit/AuditPage';
import { WarehousePage } from './pages/warehouse/WarehousePage';
import { InventoryListPage } from './pages/inventory/InventoryListPage';
import { VariantStockPage } from './pages/inventory/VariantStockPage';
import { LedgerPage } from './pages/inventory/LedgerPage';
import { OpeningStockPage } from './pages/inventory/OpeningStockPage';
import { TransferPage } from './pages/inventory/TransferPage';
import { AdjustmentPage } from './pages/inventory/AdjustmentPage';
import { StockCountPage } from './pages/inventory/StockCountPage';
import { AlertsPage } from './pages/inventory/AlertsPage';
import { ReservationsPage } from './pages/inventory/ReservationsPage';
import { BarcodePreviewPage } from './pages/barcode/BarcodePreviewPage';
import { ScannerPage } from './pages/barcode/ScannerPage';
import { LookupSettingsPage } from './pages/barcode/LookupSettingsPage';
import { PublicLookupPage } from './pages/public/PublicLookupPage';
import type { ReactNode } from 'react';

function RequireAuth({ children }: { children: ReactNode }) {
  const { me, loading } = useAuth();
  const location = useLocation();
  if (loading) return <Spinner label="Checking session" />;
  if (!me) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  return <AppLayout>{children}</AppLayout>;
}

function VariantStockPageWrapper() {
  const { variantId } = useParams();
  return <VariantStockPage variantId={variantId ?? ''} />;
}

function RequirePermission({ permission, children }: { permission: string; children: ReactNode }) {
  const { hasPermission } = useAuth();
  if (!hasPermission(permission)) {
    return (
      <div style={{ padding: 40, textAlign: 'center', color: 'var(--ink-secondary)' }}>
        <h3 style={{ color: 'var(--navy)' }}>No access</h3>
        <p>You do not have permission to view this screen. Contact an administrator.</p>
      </div>
    );
  }
  return <>{children}</>;
}

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />

      <Route path="/" element={<RequireAuth><DashboardPage /></RequireAuth>} />
      <Route path="/products" element={
        <RequireAuth><RequirePermission permission="PRODUCT_VIEW"><ProductListPage /></RequirePermission></RequireAuth>} />
      <Route path="/products/new" element={
        <RequireAuth><RequirePermission permission="PRODUCT_CREATE"><ProductFormPage /></RequirePermission></RequireAuth>} />
      <Route path="/products/:id" element={
        <RequireAuth><RequirePermission permission="PRODUCT_VIEW"><ProductDetailPage /></RequirePermission></RequireAuth>} />
      <Route path="/products/:id/edit" element={
        <RequireAuth><RequirePermission permission="PRODUCT_UPDATE"><ProductFormPage /></RequirePermission></RequireAuth>} />
      <Route path="/categories" element={
        <RequireAuth><RequirePermission permission="CATEGORY_VIEW"><CategoryPage /></RequirePermission></RequireAuth>} />
      <Route path="/brands" element={
        <RequireAuth><RequirePermission permission="BRAND_VIEW"><BrandPage /></RequirePermission></RequireAuth>} />
      <Route path="/attributes" element={
        <RequireAuth><RequirePermission permission="ATTRIBUTE_VIEW"><AttributePage /></RequirePermission></RequireAuth>} />
      <Route path="/import-export" element={
        <RequireAuth><RequirePermission permission="IMPORT_JOB_VIEW"><ImportExportPage /></RequirePermission></RequireAuth>} />
      <Route path="/users" element={
        <RequireAuth><RequirePermission permission="USER_VIEW"><UserListPage /></RequirePermission></RequireAuth>} />
      <Route path="/users/new" element={
        <RequireAuth><RequirePermission permission="USER_CREATE"><UserFormPage /></RequirePermission></RequireAuth>} />
      <Route path="/users/:id/edit" element={
        <RequireAuth><RequirePermission permission="USER_UPDATE"><UserFormPage /></RequirePermission></RequireAuth>} />
      <Route path="/roles" element={
        <RequireAuth><RequirePermission permission="ROLE_VIEW"><RolePage /></RequirePermission></RequireAuth>} />
      <Route path="/settings/company" element={
        <RequireAuth><RequirePermission permission="COMPANY_VIEW"><CompanySettingsPage /></RequirePermission></RequireAuth>} />
      <Route path="/settings/system" element={
        <RequireAuth><RequirePermission permission="SETTINGS_VIEW"><SystemSettingsPage /></RequirePermission></RequireAuth>} />
      <Route path="/profile" element={<RequireAuth><ProfilePage /></RequireAuth>} />
      <Route path="/audit" element={
        <RequireAuth><RequirePermission permission="AUDIT_VIEW"><AuditPage /></RequirePermission></RequireAuth>} />
      <Route path="/l/:token" element={<PublicLookupPage />} />
      <Route path="/warehouse" element={
        <RequireAuth><RequirePermission permission="WAREHOUSE_VIEW"><WarehousePage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory" element={
        <RequireAuth><RequirePermission permission="INVENTORY_VIEW"><InventoryListPage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/variants/:variantId" element={
        <RequireAuth><RequirePermission permission="INVENTORY_VIEW"><VariantStockPageWrapper /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/ledger" element={
        <RequireAuth><RequirePermission permission="INVENTORY_LEDGER_VIEW"><LedgerPage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/opening-stock" element={
        <RequireAuth><RequirePermission permission="INVENTORY_OPENING_STOCK"><OpeningStockPage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/movements" element={
        <RequireAuth><RequirePermission permission="INVENTORY_MOVEMENT_CREATE"><TransferPage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/adjustments" element={
        <RequireAuth><RequirePermission permission="INVENTORY_ADJUSTMENT_CREATE"><AdjustmentPage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/counts" element={
        <RequireAuth><RequirePermission permission="INVENTORY_STOCK_COUNT"><StockCountPage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/alerts" element={
        <RequireAuth><RequirePermission permission="INVENTORY_VIEW"><AlertsPage /></RequirePermission></RequireAuth>} />
      <Route path="/inventory/reservations" element={
        <RequireAuth><RequirePermission permission="INVENTORY_RESERVATION_MANAGE"><ReservationsPage /></RequirePermission></RequireAuth>} />
      <Route path="/barcode/labels" element={
        <RequireAuth><RequirePermission permission="BARCODE_VIEW"><BarcodePreviewPage /></RequirePermission></RequireAuth>} />
      <Route path="/scan" element={
        <RequireAuth><RequirePermission permission="BARCODE_SCAN"><ScannerPage /></RequirePermission></RequireAuth>} />
      <Route path="/barcode/settings" element={
        <RequireAuth><RequirePermission permission="BARCODE_LOOKUP_SETTINGS"><LookupSettingsPage /></RequirePermission></RequireAuth>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
