#!/usr/bin/env python3
"""Register Phase 3 procurement routes + imports in App.tsx."""
import pathlib

app = pathlib.Path("frontend/src/App.tsx")
s = app.read_text()

imports = '''import SupplierListPage, { CreateSupplierModal as _csm } from './pages/suppliers/SupplierListPage';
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
'''
s = s.replace("import type { ReactNode } from 'react';", imports + "import type { ReactNode } from 'react';")

routes = '''      {/* -------- Phase 3 procurement -------- */}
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
      <Route path="*" element={<Navigate to="/" replace />} />'''

s = s.replace('      <Route path="*" element={<Navigate to="/" replace />} />', routes)

# standalone create-supplier page wrapper (modal needs a host)
s = s.replace("export function App() {",
"""function SupplierCreateStandalone() {
  const navigate = useNavigate();
  return (
    <div className="page">
      <PageHeader title="Add supplier" breadcrumb={<button className="linklike" onClick={() => navigate('/suppliers')}>Suppliers</button>} />
      <CreateSupplierModal open onClose={() => navigate('/suppliers')} onCreated={(id) => navigate(`/suppliers/${id}`)} />
    </div>
  );
}

export function App() {""")

app.write_text(s)
print("App.tsx routes registered")
