import { useEffect, useState } from 'react';
import { CheckCircle2, Plus, ShoppingCart, XCircle } from 'lucide-react';
import { get } from '../../api/client';
import { gelaxApi } from '../../api/gelax';
import { Badge, Button, Field, Input, Modal, PageHeader, Select } from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';

export default function WholesaleEnquiriesPage() {
  const { hasPermission } = useAuth();
  const canReview = hasPermission('SALES_ORDER_APPROVE') || hasPermission('PURCHASE_COST_VIEW');

  const [enquiries, setEnquiries] = useState<any[]>([]);
  const [customers, setCustomers] = useState<any[]>([]);
  const [statusFilter, setStatusFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  const [modalOpen, setModalOpen] = useState(false);
  const [customerId, setCustomerId] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [customerMobile, setCustomerMobile] = useState('');
  const [productCode, setProductCode] = useState('');
  const [requestedSize, setRequestedSize] = useState('');
  const [requestedQty, setRequestedQty] = useState('1');
  const [notes, setNotes] = useState('');
  const [saving, setSaving] = useState(false);

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await gelaxApi.wholesaleEnquiries(statusFilter || undefined);
      setEnquiries(data);
    } catch (e: any) {
      setError(e?.message ?? 'Failed to load wholesale enquiries');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
    get<any>('/customers?size=100').then((r) => setCustomers(r?.content || [])).catch(() => setCustomers([]));
  }, [statusFilter]);

  const onCustomerSelect = (cid: string) => {
    setCustomerId(cid);
    const found = customers.find((c) => c.id === cid);
    if (found) {
      setCustomerName(found.businessName || '');
      setCustomerMobile(found.mobile || '');
    }
  };

  const handleCreate = async () => {
    setSaving(true);
    setError(null);
    try {
      await gelaxApi.createWholesaleEnquiry({
        customerId: customerId || undefined,
        customerName: customerName.trim(),
        customerMobile: customerMobile.trim() || undefined,
        productCode: productCode.trim(),
        requestedSize: requestedSize.trim(),
        requestedQty: Number(requestedQty),
        notes: notes.trim() || undefined,
      });
      setModalOpen(false);
      setCustomerId('');
      setCustomerName('');
      setCustomerMobile('');
      setProductCode('');
      setRequestedSize('');
      setRequestedQty('1');
      setNotes('');
      setNotice('Wholesale product enquiry recorded.');
      await load();
    } catch (e: any) {
      setError(e?.message ?? 'Failed to create enquiry');
    } finally {
      setSaving(false);
    }
  };

  const handleAction = async (id: string, action: 'approve' | 'reject' | 'order') => {
    setBusyId(id);
    setError(null);
    setNotice(null);
    try {
      if (action === 'approve') {
        await gelaxApi.approveWholesaleEnquiry(id);
        setNotice('Enquiry approved after live stock check.');
      } else if (action === 'reject') {
        await gelaxApi.rejectWholesaleEnquiry(id);
        setNotice('Enquiry rejected.');
      } else {
        const res = await gelaxApi.createOrderFromEnquiry(id);
        setNotice(`Wholesale order ${res.orderNo} created & stock reserved.`);
      }
      await load();
    } catch (e: any) {
      setError(e?.message ?? 'Action failed');
    } finally {
      setBusyId(null);
    }
  };

  const statusTone = (st: string) => {
    if (st === 'APPROVED' || st === 'CONVERTED') return 'success';
    if (st === 'REJECTED') return 'danger';
    return 'warning';
  };

  return (
    <div className="page">
      <PageHeader
        title="Wholesaler Product Requests"
        subtitle="Capture incoming wholesale enquiries, verify live sellable stock, and convert to reserved orders"
        actions={
          <Button variant="primary" onClick={() => setModalOpen(true)}>
            <Plus size={15} /> New Product Request
          </Button>
        }
      />

      {error && <div className="alert-error">{error}</div>}
      {notice && <div className="badge badge-success" style={{ padding: 10, marginBottom: 12, display: 'block' }}>{notice}</div>}

      <div className="card" style={{ marginBottom: 12, display: 'flex', gap: 12, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <div style={{ minWidth: 200 }}>
          <Field label="Filter by Status">
            <Select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
              <option value="">All Requests</option>
              <option value="PENDING">Pending</option>
              <option value="APPROVED">Approved</option>
              <option value="CONVERTED">Converted to Order</option>
              <option value="REJECTED">Rejected</option>
            </Select>
          </Field>
        </div>
        <Button variant="secondary" onClick={load}>Refresh Live Stock</Button>
      </div>

      <div className="card" style={{ overflowX: 'auto' }}>
        {loading ? (
          <div className="text-muted">Loading enquiries...</div>
        ) : enquiries.length === 0 ? (
          <div className="text-muted">No wholesale product requests found.</div>
        ) : (
          <table className="table">
            <thead>
              <tr>
                <th>Enquiry #</th>
                <th>Customer</th>
                <th>Product</th>
                <th>Size</th>
                <th>Requested Qty</th>
                <th>Live Stock</th>
                <th>Status</th>
                <th>Date</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {enquiries.map((e) => {
                const live = Number(e.live_available_qty || 0);
                const req = Number(e.requested_qty || 0);
                const sufficient = live >= req;
                return (
                  <tr key={e.id}>
                    <td><code>{e.enquiry_no}</code></td>
                    <td>
                      <div><strong>{e.customer_name}</strong></div>
                      {e.customer_mobile && <div className="text-muted" style={{ fontSize: 12 }}>{e.customer_mobile}</div>}
                    </td>
                    <td>
                      <div>{e.product_name}</div>
                      <div className="text-muted" style={{ fontSize: 12 }}><code>{e.product_code}</code></div>
                    </td>
                    <td><strong>{e.requested_size}</strong></td>
                    <td>{req}</td>
                    <td>
                      <Badge tone={sufficient ? 'success' : 'danger'}>
                        {live} avail
                      </Badge>
                    </td>
                    <td><Badge tone={statusTone(e.status)}>{e.status}</Badge></td>
                    <td style={{ fontSize: 12 }}>{e.created_at ? new Date(e.created_at).toLocaleDateString('en-IN') : '—'}</td>
                    <td>
                      {canReview && (e.status === 'PENDING' || e.status === 'APPROVED') ? (
                        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                          {e.status === 'PENDING' && (
                            <Button
                              small
                              variant="secondary"
                              disabled={busyId === e.id || !sufficient}
                              onClick={() => handleAction(e.id, 'approve')}
                            >
                              <CheckCircle2 size={13} /> Approve
                            </Button>
                          )}
                          <Button
                            small
                            variant="primary"
                            disabled={busyId === e.id || !sufficient}
                            onClick={() => handleAction(e.id, 'order')}
                          >
                            <ShoppingCart size={13} /> Create Order
                          </Button>
                          <Button
                            small
                            variant="ghost"
                            disabled={busyId === e.id}
                            onClick={() => handleAction(e.id, 'reject')}
                          >
                            <XCircle size={13} /> Reject
                          </Button>
                        </div>
                      ) : (
                        <span className="text-muted" style={{ fontSize: 12 }}>
                          {e.status === 'CONVERTED' ? 'Order Created' : '—'}
                        </span>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </div>

      {modalOpen && (
        <Modal open title="Record Wholesale Product Request" onClose={() => setModalOpen(false)} width={560}>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <Field label="Select Registered Customer (optional)">
              <Select value={customerId} onChange={(e) => onCustomerSelect(e.target.value)}>
                <option value="">-- Select or type below --</option>
                {customers.map((c) => (
                  <option key={c.id} value={c.id}>{c.businessName} ({c.mobile || 'No mobile'})</option>
                ))}
              </Select>
            </Field>
            <Field label="Customer / Business Name" required>
              <Input value={customerName} onChange={(e) => setCustomerName(e.target.value)} />
            </Field>
            <Field label="Customer Mobile">
              <Input value={customerMobile} onChange={(e) => setCustomerMobile(e.target.value)} />
            </Field>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 10 }}>
              <Field label="Product Code" required>
                <Input placeholder="e.g. CN-AIRMAX-0001" value={productCode} onChange={(e) => setProductCode(e.target.value)} />
              </Field>
              <Field label="Size" required>
                <Input placeholder="e.g. 8" value={requestedSize} onChange={(e) => setRequestedSize(e.target.value)} />
              </Field>
              <Field label="Qty" required>
                <Input type="number" min={1} value={requestedQty} onChange={(e) => setRequestedQty(e.target.value)} />
              </Field>
            </div>
            <Field label="Notes">
              <Input placeholder="Packaging preference, delivery timeline..." value={notes} onChange={(e) => setNotes(e.target.value)} />
            </Field>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 8 }}>
              <Button variant="ghost" onClick={() => setModalOpen(false)}>Cancel</Button>
              <Button
                variant="primary"
                disabled={saving || !customerName.trim() || !productCode.trim() || !requestedSize.trim()}
                onClick={handleCreate}
              >
                {saving ? 'Saving...' : 'Save Enquiry'}
              </Button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
