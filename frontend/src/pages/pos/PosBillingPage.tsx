import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, EmptyState, ErrorState, Spinner, Badge, Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { posApi, cartApi, salesApi, type CartView, type ProductRow, type CheckoutResponse, type SaleView, type PaymentRequest } from '../../api/pos';
import { gelaxApi } from '../../api/gelax';
import { ProductThumbnail } from '../../components/ui/ProductThumbnail';
import { procurementLookups } from '../../api/procurement';
import { formatInr } from '../../lib/format';

const SALES_CHANNELS = [
  ['PHYSICAL_SHOP', 'Physical Shop / Retail'],
  ['LNKICKS_WEBSITE', 'LNKICKS Website'],
  ['10A_QUALITY_WEBSITE', '10A QUALITY Website'],
  ['MEESHO', 'Meesho / Online Marketplace'],
  ['WHOLESALE', 'Wholesale'],
  ['RESELLER', 'Reseller'],
  ['OTHER', 'Other'],
] as const;

/**
 * POS-001 main billing + POS-002 search + POS-003 barcode + POS-004 cart +
 * POS-005 payment checkout + POS-006 invoice preview (A4 + thermal print).
 * Keyboard-first: barcode input grabs Enter; repeated scans raise qty.
 * Carts are server-side; stock moves only at checkout.
 */
export default function PosBillingPage() {
  const { hasPermission } = useAuth();
  const qc = useQueryClient();

  const [barcode, setBarcode] = useState('');
  const [search, setSearch] = useState('');
  const [warehouseId, setWarehouseId] = useState('');
  const [terminalId, setTerminalId] = useState('');
  const [shiftId, setShiftId] = useState('');
  const [cartId, setCartId] = useState('');
  const [salesChannel, setSalesChannel] = useState('PHYSICAL_SHOP');
  const [customer, setCustomer] = useState({ name: '', mobile: '', gstin: '', state: '', address: '', city: '', village: '', pincode: '' });
  const [masterPicker, setMasterPicker] = useState<any | null>(null);
  const [invoiceDiscountAmount, setInvoiceDiscountAmount] = useState('0');
  const [paying, setPaying] = useState(false);
  const [invoice, setInvoice] = useState<SaleView | null>(null);

  const terminals = useQuery({ queryKey: ['pos-terminals'], queryFn: posApi.terminals });
  const settings = useQuery({ queryKey: ['pos-settings'], queryFn: posApi.settings });
  const openShifts = useQuery({ queryKey: ['pos-open-shifts'], queryFn: shiftApiOpenShifts, refetchInterval: 30000 });
  const results = useQuery({
    queryKey: ['pos-products', warehouseId, search],
    queryFn: () => posApi.search(warehouseId, search, undefined, 30),
    enabled: !!warehouseId,
  });
  const cart = useQuery({
    queryKey: ['pos-cart', cartId],
    queryFn: () => cartApi.get(cartId),
    enabled: !!cartId,
  });
  const held = useQuery({
    queryKey: ['pos-held'],
    queryFn: cartApi.held,
    refetchInterval: 20000,
  });

  // helper to avoid import cycle noise
  function shiftApiOpenShifts() {
    return import('../../api/pos').then((m) => m.shiftApi.openShifts());
  }

  useEffect(() => {
    if (!warehouseId && terminals.data?.length) setWarehouseId(terminals.data[0].warehouseId);
    if (!terminalId && terminals.data?.length) setTerminalId(terminals.data[0].id);
    if (!shiftId && openShifts.data?.length) {
      const mine = openShifts.data.find((s) => s.terminalId === terminalId);
      if (mine) setShiftId(mine.id);
    }
    document.getElementById('pos-barcode')?.focus();
  }, [terminals.data, openShifts.data, terminalId, warehouseId, shiftId]);

  const upsert = useMutation({
    mutationFn: async (items: { variantId: string; qty: number; unitPrice?: number; discountPercent?: number }[]) => {
      const body = {
        warehouseId, terminalId: terminalId || undefined, shiftId: shiftId || undefined,
        salesChannel,
        customerName: customer.name || undefined, customerMobile: customer.mobile || undefined,
        customerGstin: customer.gstin || undefined, customerState: customer.state || undefined,
        customerAddress: customer.address || undefined, customerCity: customer.city || undefined,
        customerVillage: customer.village || undefined, customerPincode: customer.pincode || undefined,
        invoiceDiscountAmount: Number(invoiceDiscountAmount) || 0,
        items,
      };
      if (!cartId) return cartApi.create(body);
      const v = cart.data?.version ?? (await cartApi.get(cartId)).version;
      return cartApi.update(cartId, v, body);
    },
    onSuccess: (c: CartView) => { setCartId(c.id); void qc.invalidateQueries({ queryKey: ['pos-cart'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const addVariant = (variantId: string, sellingPrice: number) => {
    const existing = cart.data?.items.find((i) => i.variantId === variantId);
    if (existing) {
      upsert.mutate(cart.data!.items.map((i) => (i.variantId === variantId ? { ...toReq(i), qty: i.qty + 1 } : toReq(i))));
    } else {
      upsert.mutate([...(cart.data?.items.map(toReq) ?? []), { variantId, qty: 1, unitPrice: sellingPrice }]);
    }
  };

  const onScan = async (code: string) => {
    if (!code.trim()) return;
    try {
      const hit = await posApi.barcode(code.trim(), warehouseId);
      if (hit.availableQty < 1) {
        toast('error', `${hit.sku} is out of stock`);
      } else {
        addVariant(hit.variantId, hit.sellingPrice);
        toast('info', `${hit.sku} — ${hit.productName}`);
      }
    } catch {
      try {
        const master = await gelaxApi.posProductLookup(code.trim(), warehouseId);
        setMasterPicker(master);
      } catch (e) {
        toast('error', e instanceof Error ? e.message : 'Product / QR not recognised');
      }
    }
    setBarcode('');
  };

  const setQty = (variantId: string, qty: number) => {
    if (!cart.data) return;
    if (qty <= 0) {
      upsert.mutate(cart.data.items.filter((i) => i.variantId !== variantId).map(toReq));
    } else {
      upsert.mutate(cart.data.items.map((i) => (i.variantId === variantId ? { ...toReq(i), qty } : toReq(i))));
    }
  };

  const [idemKey, setIdemKey] = useState(() => crypto.randomUUID());
  const checkout = useMutation({
    mutationFn: (payments: PaymentRequest[]) =>
      salesApi.checkout({ cartId: cartId, payments, salesChannel } as any, idemKey),
    onSuccess: (res: CheckoutResponse) => {
      toast('success', `Invoice ${res.invoiceNo} completed`);
      setCartId('');
      setIdemKey(crypto.randomUUID());
      setInvoice(null);
      void qc.invalidateQueries({ queryKey: ['pos-cart'] });
      void qc.invalidateQueries({ queryKey: ['pos-open-shifts'] });
      return salesApi.get(res.saleId).then(setInvoice);
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Checkout failed'),
  });

  if (!hasPermission('POS_ACCESS')) return <ErrorState message="You need POS_ACCESS permission" />;
  if (terminals.isLoading || settings.isLoading) return <Spinner />;

  const items = cart.data?.items ?? [];
  const subtotal = items.reduce((sum, i) => sum + i.unitPrice * (1 - i.discountPercent / 100) * i.qty, 0);
  const grand = Math.max(0, subtotal - (Number(invoiceDiscountAmount) || 0));

  return (
    <div className="page" style={{ maxWidth: 'none' }}>
      <PageHeader
        title="Point of Sale"
        subtitle="Keyboard-first billing — scan, add, discount, collect"
        actions={<>
          {terminalId && <Badge tone="muted">Register selected</Badge>}
          {shiftId ? <Badge tone="success">Shift open</Badge> : <Badge tone="warning">No shift — open one in Cash Register</Badge>}
        </>}
      />
      <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1.2fr) minmax(0, 1fr)', gap: 14, alignItems: 'start' }} className="pos-grid">
        {/* left: search + barcode + results */}
        <section style={{ display: 'grid', gap: 10 }}>
          <div className="card" style={{ padding: 12, display: 'grid', gap: 8 }}>
            <Field label="Barcode scan" hint="USB scanner acts as keyboard — Enter adds the item">
              <Input id="pos-barcode" value={barcode} onChange={(e) => setBarcode(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter') void onScan(barcode); }}
                placeholder="Scan a barcode…" autoFocus />
            </Field>
            <Field label="Product search" hint="SKU / name / article / colour">
              <Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search products…" />
            </Field>
          </div>
          {results.isLoading && <Spinner />}
          {results.isError && <ErrorState message={(results.error as Error).message} />}
          {!results.isLoading && (results.data?.length ?? 0) === 0 && (
            <EmptyState title="No products match" description="Scan a barcode or change the search." />
          )}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(210px, 1fr))', gap: 8 }}>
            {(results.data ?? []).map((p) => (
              <button key={p.variantId} onClick={() => addVariant(p.variantId, p.sellingPrice)}
                disabled={p.availableQty < 1}
                className="card" style={{ padding: 10, textAlign: 'left', cursor: p.availableQty < 1 ? 'not-allowed' : 'pointer', opacity: p.availableQty < 1 ? 0.55 : 1 }}>
                <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
                  <ProductThumbnail mainImageId={p.mainImageId} alt={p.productName} size={40} />
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontWeight: 600, fontSize: 'var(--text-sm)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{p.productName}</div>
                    <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
                      {p.sku} · {p.sizeValue ?? '—'} · {p.colorName ?? '—'}
                    </div>
                  </div>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: 8 }}>
                  <b>{formatInr(p.sellingPrice)}</b>
                  <Badge tone={p.availableQty > 5 ? 'success' : p.availableQty > 0 ? 'warning' : 'danger'}>
                    {p.availableQty} in stock
                  </Badge>
                </div>
              </button>
            ))}
          </div>
        </section>

        {/* right: channel + customer + cart */}
        <section style={{ display: 'grid', gap: 10, position: 'sticky', top: 12 }}>
          <div className="card" style={{ padding: 12, display: 'grid', gap: 8 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
              <Field label="Sales Channel">
                <Select value={salesChannel} onChange={(e) => setSalesChannel(e.target.value)}>
                  {SALES_CHANNELS.map(([k, label]) => <option key={k} value={k}>{label}</option>)}
                </Select>
              </Field>
              <Field label="Customer / Buyer Name">
                <Input value={customer.name} onChange={(e) => setCustomer({ ...customer, name: e.target.value })} placeholder="Walk-in / Buyer" />
              </Field>
              <Field label="Mobile Number">
                <Input value={customer.mobile} onChange={(e) => setCustomer({ ...customer, mobile: e.target.value })} placeholder="10-digit mobile" />
              </Field>
              <Field label="City / Village">
                <Input value={customer.city} onChange={(e) => setCustomer({ ...customer, city: e.target.value })} placeholder="City or Locality" />
              </Field>
            </div>
            <details>
              <summary style={{ fontSize: 12, color: 'var(--ink-secondary)', cursor: 'pointer' }}>More address fields (Address, Village, State, PIN)</summary>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginTop: 8 }}>
                <Field label="Full Address"><Input value={customer.address} onChange={(e) => setCustomer({ ...customer, address: e.target.value })} /></Field>
                <Field label="Village / Locality"><Input value={customer.village} onChange={(e) => setCustomer({ ...customer, village: e.target.value })} /></Field>
                <Field label="State"><Input value={customer.state} onChange={(e) => setCustomer({ ...customer, state: e.target.value })} /></Field>
                <Field label="PIN Code"><Input value={customer.pincode} onChange={(e) => setCustomer({ ...customer, pincode: e.target.value })} /></Field>
              </div>
            </details>
          </div>
          <div className="card" style={{ padding: 12 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
              <b>Current bill</b>
              {cartId && <Button small variant="secondary" disabled={!hasPermission('POS_HOLD_SALE') || upsert.isPending}
                onClick={() => cartApi.hold(cartId).then(() => { setCartId(''); toast('info', 'Bill held'); })}>Hold</Button>}
            </div>
            {items.length === 0 && <EmptyState title="Cart empty" description="Scan a barcode or tap a product." />}
            {items.map((i) => (
              <div key={i.variantId} style={{ display: 'grid', gridTemplateColumns: '1fr auto auto auto', gap: 8, alignItems: 'center', padding: '6px 0', borderBottom: '1px solid var(--border)' }}>
                <div>
                  <div style={{ fontWeight: 600, fontSize: 'var(--text-sm)' }}>{i.productName}</div>
                  <div style={{ fontSize: 'var(--text-xs)', color: 'var(--ink-secondary)' }}>
                    {i.sku} · {i.sizeValue} · {formatInr(i.unitPrice)}
                    {i.discountPercent > 0 && <> · −{i.discountPercent}% {i.discountApprovedBy ? '(approved)' : ''}</>}
                  </div>
                </div>
                <Input type="number" min="1" step="1" style={{ width: 64 }} value={i.qty}
                  onChange={(e) => setQty(i.variantId, Number(e.target.value))} />
                <b style={{ minWidth: 72, textAlign: 'right' }}>{formatInr(i.unitPrice * (1 - i.discountPercent / 100) * i.qty)}</b>
                <Button small variant="ghost" onClick={() => setQty(i.variantId, 0)}>✕</Button>
              </div>
            ))}
            <div style={{ marginTop: 10, display: 'grid', gap: 8 }}>
              <Field label="Invoice discount (₹)"><Input type="number" min="0" step="0.01" value={invoiceDiscountAmount}
                onChange={(e) => setInvoiceDiscountAmount(e.target.value)} /></Field>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 'var(--text-sm)' }}>
                <span>Subtotal</span><b>{formatInr(subtotal)}</b>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700 }}>
                <span>Payable</span><span>{formatInr(grand)}</span>
              </div>
              <Button disabled={items.length === 0 || !hasPermission('POS_PROCESS_PAYMENT') || upsert.isPending}
                onClick={() => setPaying(true)}>Collect payment</Button>
            </div>
          </div>
          {(held.data?.length ?? 0) > 0 && (
            <div className="card" style={{ padding: 12 }}>
              <b style={{ fontSize: 'var(--text-sm)' }}>Held bills</b>
              {held.data!.map((h) => (
                <div key={h.id} style={{ display: 'flex', justifyContent: 'space-between', padding: '4px 0' }}>
                  <span style={{ fontSize: 'var(--text-sm)' }}>{h.items.length} items · {formatInr(h.estimatedTotal)}</span>
                  <Button small variant="secondary" disabled={!hasPermission('POS_RESUME_SALE')}
                    onClick={() => cartApi.resume(h.id).then(() => { setCartId(h.id); toast('info', 'Bill resumed'); })}>Resume</Button>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>

      {masterPicker && (
        <Modal open={!!masterPicker} title={`Select Size — ${masterPicker.productName}`} onClose={() => setMasterPicker(null)} width={560}>
          <div style={{ display: 'grid', gap: 12 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
              <ProductThumbnail mainImageId={masterPicker.mainImageId} alt={masterPicker.productName} size={52} />
              <div>
                <div style={{ fontWeight: 700 }}>{masterPicker.productName} ({masterPicker.productCode})</div>
                <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>
                  Model: {masterPicker.modelName} · Origin: {masterPicker.origin}
                  {masterPicker.hsnCode ? ` · HSN: ${masterPicker.hsnCode}` : ''}
                </div>
              </div>
            </div>
            <div style={{ display: 'grid', gap: 8 }}>
              {(masterPicker.variants ?? []).map((v: any) => (
                <div key={v.variantId} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: 10, border: '1px solid var(--border)', borderRadius: 10 }}>
                  <div>
                    <div style={{ fontWeight: 600 }}>Size {v.sizeValue} · {v.packaging === 'WITHOUT_BOX' ? 'Without Box' : 'With Box'}</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                      {v.sku} · Available: <strong>{v.availableQty} pairs</strong>
                      {(v.locations ?? []).length > 0 && ` · ${(v.locations ?? []).map((l: any) => `${l.rackCode || ''}>${l.shelfCode || ''}(${l.qty})`).join(', ')}`}
                    </div>
                  </div>
                  <Button
                    small
                    disabled={Number(v.availableQty) < 1}
                    onClick={() => {
                      addVariant(v.variantId, Number(v.sellingPrice ?? 0));
                      setMasterPicker(null);
                    }}
                  >
                    Add ({formatInr(Number(v.sellingPrice ?? 0))})
                  </Button>
                </div>
              ))}
            </div>
          </div>
        </Modal>
      )}
      {paying && cart.data && (
        <PaymentModal cart={cart.data} payable={grand}
          onClose={() => setPaying(false)}
          onCollect={(payments) => { setPaying(false); checkout.mutate(payments); }} />
      )}
      {invoice && <InvoiceModal sale={invoice} onClose={() => setInvoice(null)} />}
    </div>
  );
}

function toReq(i: CartView['items'][number]) {
  return { variantId: i.variantId, qty: i.qty, unitPrice: i.unitPrice, discountPercent: i.discountPercent };
}

/** POS-005 payment modal: cash (change due), UPI, card, split. */
export function PaymentModal({ cart, payable, onClose, onCollect }: {
  cart: CartView; payable: number; onClose: () => void; onCollect: (payments: PaymentRequest[]) => void;
}) {
  const [entries, setEntries] = useState<PaymentRequest[]>([{ method: 'CASH', amount: payable, tenderedAmount: payable }]);
  const applied = entries.reduce((s, e) => s + (Number(e.amount) || 0), 0);
  const collectedNow = entries
    .filter((e) => e.method !== 'COD')
    .reduce((s, e) => s + (Number(e.amount) || 0), 0);
  const remainingDue = Math.max(0, payable - collectedNow);
  const change = entries.filter((e) => e.method === 'CASH')
    .reduce((s, e) => s + Math.max(0, (Number(e.tenderedAmount) || 0) - (Number(e.amount) || 0)), 0);
  const valid = applied >= 0 && applied <= payable && entries.every((e) => Number(e.amount) >= 0);

  const setEntry = (idx: number, patch: Partial<PaymentRequest>) =>
    setEntries((p) => p.map((e, i) => (i === idx ? { ...e, ...patch } : e)));

  return (
    <Modal open title={`Collect ${formatInr(payable)}`} onClose={onClose} width={580}>
      <div style={{ display: 'grid', gap: 10 }}>
        {entries.map((e, idx) => (
          <div key={idx} className="card" style={{ padding: 10, display: 'grid', gridTemplateColumns: '140px 1fr 1fr auto', gap: 8, alignItems: 'end' }}>
            <Field label="Method">
              <Select value={e.method} onChange={(ev) => setEntry(idx, { method: ev.target.value as PaymentRequest['method'] })}>
                <option value="CASH">Cash</option>
                <option value="UPI">UPI</option>
                <option value="CARD">Card</option>
                <option value="BANK_TRANSFER">Bank Transfer</option>
                <option value="COD">COD (Due)</option>
                <option value="OTHER">Other</option>
              </Select>
            </Field>
            <Field label="Amount (₹)">
              <Input type="number" min="0" step="0.01" value={e.amount}
                onChange={(ev) => setEntry(idx, { amount: Number(ev.target.value) })} />
            </Field>
            {e.method === 'CASH' ? (
              <Field label="Cash tendered (₹)">
                <Input type="number" min="0" step="0.01" value={e.tenderedAmount ?? ''}
                  onChange={(ev) => setEntry(idx, { tenderedAmount: Number(ev.target.value) })} />
              </Field>
            ) : (
              <Field label="Reference / Txn ID (optional)">
                <Input value={e.txnId ?? e.referenceNo ?? ''} placeholder="Txn / Ref ID"
                  onChange={(ev) => setEntry(idx, e.method === 'UPI'
                    ? { txnId: ev.target.value } : { referenceNo: ev.target.value })} />
              </Field>
            )}
            <Button small variant="ghost" onClick={() => setEntries((p) => p.filter((_, i) => i !== idx))}
              disabled={entries.length === 1}>✕</Button>
          </div>
        ))}
        {entries.length < 3 && (
          <Button small variant="secondary" onClick={() => setEntries((p) => [...p, { method: 'UPI', amount: Math.max(0, payable - applied) }])}>
            + Split payment
          </Button>
        )}
        <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <span>Received Now: <b>{formatInr(collectedNow)}</b></span>
          <span>Remaining Due: <b style={{ color: remainingDue > 0 ? 'var(--warning)' : 'var(--success)' }}>{formatInr(remainingDue)}</b></span>
          {change > 0 && <span>Change due: <b>{formatInr(change)}</b></span>}
        </div>
        {applied > payable && <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 12px', borderRadius: 6 }}>
          Applied amount cannot exceed payable total ({formatInr(payable)}).
        </div>}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button disabled={!valid} onClick={() => onCollect(entries.filter((e) => Number(e.amount) > 0).map((e) => ({ ...e, amount: Number(e.amount), tenderedAmount: e.tenderedAmount == null ? undefined : Number(e.tenderedAmount) })))}>
            Collect Payment / Complete Sale
          </Button>
        </div>
      </div>
    </Modal>
  );
}

/** POS-006 invoice preview with A4 + thermal print styles. */
export function InvoiceModal({ sale, onClose }: { sale: SaleView; onClose: () => void }) {
  const [paper, setPaper] = useState<'A4' | '80mm' | '58mm'>('A4');
  const width = paper === 'A4' ? 720 : paper === '80mm' ? 302 : 220;
  return (
    <Modal open title={`Invoice ${sale.invoiceNo}`} onClose={onClose} width={760}>
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginBottom: 8 }}>
        <Select value={paper} onChange={(e) => setPaper(e.target.value as 'A4' | '80mm' | '58mm')} style={{ width: 160 }}>
          <option value="A4">A4</option>
          <option value="80mm">Thermal 80 mm</option>
          <option value="58mm">Thermal 58 mm</option>
        </Select>
        <Button small onClick={() => window.print()}>Print</Button>
      </div>
      <div id="pos-invoice" style={{ width: `min(100%, ${width}px)`, margin: '0 auto', background: '#fff', color: '#111', padding: paper === 'A4' ? 24 : 8, fontSize: paper === 'A4' ? 14 : 11, fontFamily: paper === 'A4' ? 'inherit' : 'monospace' }}>
        <div style={{ textAlign: 'center', borderBottom: '2px solid #17365d', paddingBottom: 8 }}>
          <div style={{ fontWeight: 800, fontSize: '1.2em', color: '#17365d' }}>M COLLECTION</div>
          <div>{sale.warehouseCode} · {sale.terminalCode ?? ''}</div>
          <div>Invoice {sale.invoiceNo} · {new Date(sale.createdAt).toLocaleString('en-IN')}</div>
          <div>Cashier: {sale.cashierName}</div>
          {sale.customerName && <div>Customer: {sale.customerName} {sale.customerMobile ?? ''}</div>}
        </div>
        <table style={{ width: '100%', borderCollapse: 'collapse', marginTop: 8 }}>
          <thead><tr>{['Item', 'Qty', 'Rate', 'Disc%', 'Total'].map((h) => (
            <th key={h} style={{ textAlign: 'left', borderBottom: '1px solid #ccc', padding: 4 }}>{h}</th>))}</tr></thead>
          <tbody>
            {sale.items.map((i) => (
              <tr key={i.id}>
                <td style={{ padding: 4 }}>{i.productName}<br /><span style={{ color: '#666' }}>{i.sku} · {i.sizeValue}</span></td>
                <td style={{ padding: 4 }}>{i.qty}</td>
                <td style={{ padding: 4 }}>{formatInr(i.unitPrice)}</td>
                <td style={{ padding: 4 }}>{i.discountPercent}</td>
                <td style={{ padding: 4, textAlign: 'right' }}>{formatInr(i.lineTotal)}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <div style={{ marginTop: 8, textAlign: 'right' }}>
          <div>Subtotal: {formatInr(sale.subtotal)}</div>
          {sale.itemDiscountTotal > 0 && <div>Item discounts: −{formatInr(sale.itemDiscountTotal)}</div>}
          {sale.invoiceDiscount > 0 && <div>Invoice discount: −{formatInr(sale.invoiceDiscount)}</div>}
          {sale.taxTotal > 0 && <div>
            {sale.gstEnabled === 'ON' && <>CGST {formatInr(sale.cgstTotal)} + SGST {formatInr(sale.sgstTotal)}{sale.igstTotal > 0 ? ` + IGST ${formatInr(sale.igstTotal)}` : ''} = </>}
            Tax {formatInr(sale.taxTotal)}
          </div>}
          <div style={{ fontWeight: 700, fontSize: '1.1em' }}>Grand total: {formatInr(sale.grandTotal)}</div>
          <div>Payment: {sale.payments.map((p) => `${p.method} ${formatInr(p.amount)} (${p.status})`).join(' + ')}</div>
          {sale.changeDue > 0 && <div>Change due: {formatInr(sale.changeDue)}</div>}
          {sale.balanceDue > 0 && <div style={{ color: '#b00' }}>Balance due: {formatInr(sale.balanceDue)}</div>}
        </div>
        {sale.returnPolicyText && <p style={{ fontSize: '0.85em', color: '#555', marginTop: 8 }}>{sale.returnPolicyText}</p>}
        {sale.invoiceFooter && <p style={{ textAlign: 'center', marginTop: 8 }}>{sale.invoiceFooter}</p>}
      </div>
    </Modal>
  );
}
void procurementLookups;
