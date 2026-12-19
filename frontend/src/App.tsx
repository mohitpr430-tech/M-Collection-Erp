import { Navigate, Route, Routes, useLocation, useNavigate, useParams } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import { AppLayout } from './components/layout/AppLayout';
import { PageHeader, Spinner } from './components/ui';
import { LoginPage } from './pages/auth/LoginPage';
import { ForgotPasswordPage } from './pages/auth/ForgotPasswordPage';
import { ResetPasswordPage } from './pages/auth/ResetPasswordPage';
import { DashboardPage } from './pages/dashboard/DashboardPage';
import { ProductListPage } from './pages/products/ProductListPage';
import { ProductFormPage } from './pages/products/ProductFormPage';
import { ProductDetailPage } from './pages/products/ProductDetailPage';
import { CatalogOverviewPage } from './pages/products/CatalogOverviewPage';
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
import { PublicQrPage } from './pages/public/PublicQrPage';
import SupplierListPage, { CreateSupplierModal } from './pages/suppliers/SupplierListPage';
import SupplierProfilePage from './pages/suppliers/SupplierProfilePage';
import RequisitionListPage from './pages/purchase/RequisitionListPage';
import RequisitionDetailPage from './pages/purchase/RequisitionDetailPage';
import PoListPage, { PoFormPage } from './pages/purchase/PoListPage';
import PoDetailPage, { PoPrintPage } from './pages/purchase/PoDetailPage';
import GrnListPage from './pages/purchase/GrnListPage';
import GrnCreatePage from './pages/purchase/GrnCreatePage';
import GrnDetailPage from './pages/purchase/GrnDetailPage';
import LandedCostPage, { ChargeDetailPage } from './pages/purchase/LandedCostPage';
import CostingPage, { VariantCostPage } from './pages/purchase/CostingPage';
import ReturnListPage from './pages/purchase/ReturnPages';
import ReturnDetailPage from './pages/purchase/ReturnPages';
import CreditNotesPage from './pages/purchase/ReturnPages';
import InvoicesPage from './pages/purchase/InvoicesPage';
import PurchaseDashboardPage from './pages/purchase/PurchaseDashboardPage';
import PosBillingPage, { PaymentModal as _pm, InvoiceModal as _im } from './pages/pos/PosBillingPage';
import SalesHistoryPage, { SaleDetailPage } from './pages/pos/SalesHistoryPage';
import SaleReturnPage, { default as ReturnsListPage } from './pages/pos/SalesReturnPage';
import ShiftsPage from './pages/pos/ShiftsPage';
import ReportsPage from './pages/pos/ReportsPage';
import PosSettingsPage from './pages/pos/PosSettingsPage';
import CustomersPage from './pages/wholesale/CustomersPage';
import WholesaleCataloguePage from './pages/wholesale/WholesaleCataloguePage';
import WholesaleEnquiriesPage from './pages/wholesale/WholesaleEnquiriesPage';
import PriceListsPage from './pages/wholesale/PriceListsPage';
import QuotationsPage from './pages/wholesale/QuotationsPage';
import OrdersPage from './pages/wholesale/OrdersPage';
import WholesaleInvoicesPage from './pages/wholesale/WholesaleInvoicesPage';
import CollectionsPage from './pages/wholesale/CollectionsPage';
import OutstandingPage from './pages/wholesale/OutstandingPage';
import ReturnsPage from './pages/wholesale/ReturnsPage';
import WholesaleDashboardPage from './pages/wholesale/WholesaleDashboardPage';
import IntegrationsPage from './pages/integrations/IntegrationsPage';
import FinancePage from './pages/accounting/FinancePage';
import GstPage from './pages/gst/GstPage';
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

function SupplierCreateStandalone() {
  const navigate = useNavigate();
  return (
    <div className="page">
      <PageHeader title="Add supplier" breadcrumb={<button className="linklike" onClick={() => navigate('/suppliers')}>Suppliers</button>} />
      <CreateSupplierModal open onClose={() => navigate('/suppliers')} onCreated={(id) => navigate(`/suppliers/${id}`)} />
    </div>
  );
}

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />
      <Route path="/q/:token" element={<PublicQrPage />} />

      <Route path="/" element={<RequireAuth><DashboardPage /></RequireAuth>} />
      <Route path="/catalog-overview" element={
        <RequireAuth><RequirePermission permission="PRODUCT_VIEW"><CatalogOverviewPage /></RequirePermission></RequireAuth>} />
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
      {/* -------- Phase 3 procurement -------- */}
      <Route path="/suppliers" element={
        <RequireAuth><RequirePermission permission="SUPPLIER_VIEW"><SupplierListPage /></RequirePermission></RequireAuth>} />
      <Route path="/suppliers/new" element={
        <RequireAuth><RequirePermission permission="SUPPLIER_CREATE"><SupplierCreateStandalone /></RequirePermission></RequireAuth>} />
      <Route path="/suppliers/:id" element={
        <RequireAuth><RequirePermission permission="SUPPLIER_VIEW"><SupplierProfilePage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase" element={
        <RequireAuth><RequirePermission permission="PURCHASE_VIEW"><PurchaseDashboardPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/requisitions" element={
        <RequireAuth><RequirePermission permission="PURCHASE_VIEW"><RequisitionListPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/requisitions/:id" element={
        <RequireAuth><RequirePermission permission="PURCHASE_VIEW"><RequisitionDetailPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/orders" element={
        <RequireAuth><RequirePermission permission="PURCHASE_VIEW"><PoListPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/orders/new" element={
        <RequireAuth><RequirePermission permission="PURCHASE_CREATE"><PoFormPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/orders/:id" element={
        <RequireAuth><RequirePermission permission="PURCHASE_VIEW"><PoDetailPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/orders/:id/print" element={
        <RequireAuth><RequirePermission permission="PURCHASE_VIEW"><PoPrintPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/receiving" element={
        <RequireAuth><RequirePermission permission="GRN_VIEW"><GrnListPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/receiving/new" element={
        <RequireAuth><RequirePermission permission="GRN_CREATE"><GrnCreatePage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/receiving/:id" element={
        <RequireAuth><RequirePermission permission="GRN_VIEW"><GrnDetailPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/costs" element={
        <RequireAuth><RequirePermission permission="LANDED_COST_VIEW"><LandedCostPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/costs/:id" element={
        <RequireAuth><RequirePermission permission="LANDED_COST_VIEW"><ChargeDetailPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/returns" element={
        <RequireAuth><RequirePermission permission="PURCHASE_RETURN_VIEW"><ReturnListPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/returns/:id" element={
        <RequireAuth><RequirePermission permission="PURCHASE_RETURN_VIEW"><ReturnDetailPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/credit-notes" element={
        <RequireAuth><RequirePermission permission="PURCHASE_RETURN_VIEW"><CreditNotesPage /></RequirePermission></RequireAuth>} />
      <Route path="/purchase/invoices" element={
        <RequireAuth><RequirePermission permission="SUPPLIER_BALANCE_VIEW"><InvoicesPage /></RequirePermission></RequireAuth>} />
      <Route path="/costing" element={
        <RequireAuth><RequirePermission permission="PURCHASE_COST_VIEW"><CostingPage /></RequirePermission></RequireAuth>} />
      <Route path="/costing/variants/:variantId" element={
        <RequireAuth><RequirePermission permission="PURCHASE_COST_VIEW"><VariantCostPage /></RequirePermission></RequireAuth>} />
      {/* -------- Phase 4 retail POS -------- */}
      <Route path="/pos" element={
        <RequireAuth><RequirePermission permission="POS_ACCESS"><PosBillingPage /></RequirePermission></RequireAuth>} />
      <Route path="/pos/sales" element={
        <RequireAuth><RequirePermission permission="POS_ACCESS"><SalesHistoryPage /></RequirePermission></RequireAuth>} />
      <Route path="/pos/sales/:id" element={
        <RequireAuth><RequirePermission permission="POS_ACCESS"><SaleDetailPage /></RequirePermission></RequireAuth>} />
      <Route path="/pos/sales/:id/return" element={
        <RequireAuth><RequirePermission permission="POS_CREATE_RETURN"><SaleReturnPage /></RequirePermission></RequireAuth>} />
      <Route path="/pos/returns" element={
        <RequireAuth><RequirePermission permission="POS_ACCESS"><ReturnsListPage /></RequirePermission></RequireAuth>} />
      <Route path="/pos/shifts" element={
        <RequireAuth><RequirePermission permission="POS_ACCESS"><ShiftsPage /></RequirePermission></RequireAuth>} />
      <Route path="/pos/reports" element={
        <RequireAuth><RequirePermission permission="POS_ACCESS"><ReportsPage /></RequirePermission></RequireAuth>} />
      <Route path="/pos/settings" element={
        <RequireAuth><RequirePermission permission="POS_ACCESS"><PosSettingsPage /></RequirePermission></RequireAuth>} />
      {/* -------- Phase 5 wholesale -------- */}
      <Route path="/wholesale" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><WholesaleDashboardPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/customers" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><CustomersPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/catalogue" element={
        <RequireAuth><RequirePermission permission="PURCHASE_COST_VIEW"><WholesaleCataloguePage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/enquiries" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><WholesaleEnquiriesPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/price-lists" element={
        <RequireAuth><RequirePermission permission="PRICE_LIST_VIEW"><PriceListsPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/quotations" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><QuotationsPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/orders" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><OrdersPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/orders/:id" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><OrdersPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/invoices" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><WholesaleInvoicesPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/collections" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><CollectionsPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/outstanding" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><OutstandingPage /></RequirePermission></RequireAuth>} />
      <Route path="/wholesale/returns" element={
        <RequireAuth><RequirePermission permission="WHOLESALE_ACCESS"><ReturnsPage /></RequirePermission></RequireAuth>} />
      <Route path="/integrations" element={
        <RequireAuth><RequirePermission permission="INTEGRATION_ACCESS"><IntegrationsPage /></RequirePermission></RequireAuth>} />
      <Route path="/finance" element={
        <RequireAuth><RequirePermission permission="ACCOUNTING_VIEW"><FinancePage /></RequirePermission></RequireAuth>} />
      <Route path="/finance/payroll" element={
        <RequireAuth><RequirePermission permission="PURCHASE_COST_VIEW"><FinancePage defaultTab="employee salary / payroll" /></RequirePermission></RequireAuth>} />
      <Route path="/gst" element={
        <RequireAuth><RequirePermission permission="GST_VIEW"><GstPage /></RequirePermission></RequireAuth>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
