import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  PageHeader, EmptyState, ErrorState, Spinner, Badge, Button, Field, Input, Select, Modal, toast,
} from '../../components/ui';
import { useAuth } from '../../auth/AuthContext';
import { posApi, cartApi, salesApi, type CartView, type CheckoutResponse, type SaleView, type PaymentRequest } from '../../api/pos';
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

const PAYMENT_METHODS: { key: PaymentRequest['method']; label: string }[] = [
  { key: 'CASH', label: 'Cash' },
  { key: 'UPI', label: 'UPI' },
  { key: 'CARD', label: 'Card' },
  { key: 'BANK_TRANSFER', label: 'Bank Transfer' },
  { key: 'COD', label: 'COD' },
  { key: 'CREDIT', label: 'Credit / Pay Later (उधार)' },
  { key: 'OTHER', label: 'Other' },
];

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

  const [customerSearch, setCustomerSearch] = useState('');
  const [customer, setCustomer] = useState({
    name: '', mobile: '', gstin: '', state: '', address: '', city: '', village: '', pincode: '',
  });
  const [dueDate, setDueDate] = useState('');
  const [invoiceDiscountAmount, setInvoiceDiscountAmount] = useState('0');

  // Explicit Size Selection state
  const [selectedProduct, setSelectedProduct] = useState<any | null>(null);
  const [selectedVariantId, setSelectedVariantId] = useState<string>('');
  const [selectedQty, setSelectedQty] = useState<string>('1');

  // Inline Payment Details state
  const [payEntries, setPayEntries] = useState<PaymentRequest[]>([{ method: 'CASH', amount: 0 }]);
  const [payAutoSync, setPayAutoSync] = useState(true);
  const [invoice, setInvoice] = useState<SaleView | null>(null);

  const terminals = useQuery({ queryKey: ['pos-terminals'], queryFn: posApi.terminals });
  const settings = useQuery({ queryKey: ['pos-settings'], queryFn: posApi.settings });
  const openShifts = useQuery({ queryKey: ['pos-open-shifts'], queryFn: shiftApiOpenShifts, refetchInterval: 30000 });

  const catalogQ = useQuery({
    queryKey: ['pos-catalog', warehouseId, search],
    queryFn: () => gelaxApi.posProductCatalog(search, warehouseId),
    enabled: !!warehouseId,
  });

  const custQ = useQuery({
    queryKey: ['pos-customers', customerSearch],
    queryFn: () => gelaxApi.posCustomerSearch(customerSearch),
    enabled: customerSearch.trim().length >= 2,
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

  const items = cart.data?.items ?? [];
  const subtotal = items.reduce((sum, i) => sum + i.unitPrice * (1 - i.discountPercent / 100) * i.qty, 0);
  const grand = Math.max(0, subtotal - (Number(invoiceDiscountAmount) || 0));

  useEffect(() => {
    if (payAutoSync) {
      setPayEntries((prev) => {
        const firstMethod = prev[0]?.method ?? 'CASH';
        if (firstMethod === 'CREDIT') {
          return [{ method: 'CREDIT', amount: 0 }];
        }
        return [{ ...prev[0], method: firstMethod, amount: Number(grand.toFixed(2)) }];
      });
    }
  }, [grand, payAutoSync]);

  const upsert = useMutation({
    mutationFn: async (nextItems: { variantId: string; qty: number; unitPrice?: number; discountPercent?: number }[]) => {
      const body = {
        warehouseId,
        terminalId: terminalId || undefined,
        shiftId: shiftId || undefined,
        salesChannel,
        customerName: customer.name || undefined,
        customerMobile: customer.mobile || undefined,
        customerGstin: customer.gstin || undefined,
        customerState: customer.state || undefined,
        customerAddress: customer.address || undefined,
        customerCity: customer.city || undefined,
        customerVillage: customer.village || undefined,
        customerPincode: customer.pincode || undefined,
        dueDate: dueDate || undefined,
        invoiceDiscountAmount: Number(invoiceDiscountAmount) || 0,
        items: nextItems,
      };
      if (!cartId) return cartApi.create(body);
      const v = cart.data?.version ?? (await cartApi.get(cartId)).version;
      return cartApi.update(cartId, v, body);
    },
    onSuccess: (c: CartView) => { setCartId(c.id); void qc.invalidateQueries({ queryKey: ['pos-cart'] }); },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Failed'),
  });

  const addVariantQty = (variantId: string, sellingPrice: number, qtyToAdd: number) => {
    const existing = cart.data?.items.find((i) => i.variantId === variantId);
    if (existing) {
      upsert.mutate(cart.data!.items.map((i) => (i.variantId === variantId ? { ...toReq(i), qty: i.qty + qtyToAdd } : toReq(i))));
    } else {
      upsert.mutate([...(cart.data?.items.map(toReq) ?? []), { variantId, qty: qtyToAdd, unitPrice: sellingPrice }]);
    }
  };

  const onScan = async (code: string) => {
    if (!code.trim()) return;
    try {
      const hit = await posApi.barcode(code.trim(), warehouseId);
      if (hit.availableQty < 1) {
        toast('error', `${hit.sku} is out of stock`);
      } else {
        addVariantQty(hit.variantId, hit.sellingPrice, 1);
        toast('info', `Added ${hit.sku} — ${hit.productName}`);
      }
    } catch {
      try {
        const master = await gelaxApi.posProductLookup(code.trim(), warehouseId);
        setSelectedProduct(master);
        const firstAvail = (master.variants ?? []).find((v: any) => Number(v.availableQty) > 0);
        setSelectedVariantId(firstAvail?.variantId ?? '');
        setSelectedQty('1');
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
    mutationFn: async (paymentsToSend: PaymentRequest[]) => {
      // Ensure latest customer & salesChannel & dueDate are synced to cart before checkout
      if (cartId && cart.data) {
        await cartApi.update(cartId, cart.data.version, {
          warehouseId,
          terminalId: terminalId || undefined,
          shiftId: shiftId || undefined,
          salesChannel,
          customerName: customer.name || undefined,
          customerMobile: customer.mobile || undefined,
          customerGstin: customer.gstin || undefined,
          customerState: customer.state || undefined,
          customerAddress: customer.address || undefined,
          customerCity: customer.city || undefined,
          customerVillage: customer.village || undefined,
          customerPincode: customer.pincode || undefined,
          dueDate: dueDate || undefined,
          invoiceDiscountAmount: Number(invoiceDiscountAmount) || 0,
          items: cart.data.items.map(toReq),
        });
      }
      return salesApi.checkout({ cartId, payments: paymentsToSend, salesChannel, dueDate: dueDate || undefined } as any, idemKey);
    },
    onSuccess: (res: CheckoutResponse) => {
      toast('success', `Invoice ${res.invoiceNo} completed (${res.paymentStatus})`);
      setCartId('');
      setIdemKey(crypto.randomUUID());
      setPayAutoSync(true);
      setPayEntries([{ method: 'CASH', amount: 0 }]);
      setInvoice(null);
      void qc.invalidateQueries({ queryKey: ['pos-cart'] });
      void qc.invalidateQueries({ queryKey: ['pos-catalog'] });
      void qc.invalidateQueries({ queryKey: ['pos-open-shifts'] });
      void qc.invalidateQueries({ queryKey: ['dashboard-operations'] });
      return salesApi.get(res.saleId).then(setInvoice);
    },
    onError: (e) => toast('error', e instanceof Error ? e.message : 'Checkout failed'),
  });

  if (!hasPermission('POS_ACCESS')) return <ErrorState message="You need POS_ACCESS permission" />;
  if (terminals.isLoading || settings.isLoading) return <Spinner />;

  const activeVariant = selectedProduct?.variants?.find((v: any) => v.variantId === selectedVariantId) ?? null;

  const hasCreditMethod = payEntries.some((e) => e.method === 'CREDIT');
  const hasCodMethod = payEntries.some((e) => e.method === 'COD');
  const receivedNow = payEntries
    .filter((e) => e.method !== 'CREDIT' && e.method !== 'COD')
    .reduce((s, e) => s + (Number(e.amount) || 0), 0);
  const remainingBalance = Math.max(0, grand - receivedNow);
  const computedPayStatus = remainingBalance === 0 && grand > 0
    ? 'PAID'
    : hasCodMethod
      ? 'COD_DUE'
      : receivedNow > 0
        ? 'PARTIALLY_PAID'
        : 'UNPAID / CREDIT';

  const creditNeedsCustomer = (hasCreditMethod || remainingBalance > 0) && (!customer.name.trim() || !customer.mobile.trim());
  const canComplete = items.length > 0 && hasPermission('POS_PROCESS_PAYMENT') && !upsert.isPending && !checkout.isPending && receivedNow <= grand && !(hasCreditMethod && creditNeedsCustomer);

  return (
    <div className="page" style={{ maxWidth: 'none' }}>
      <PageHeader
        title="Point of Sale"
        subtitle="Select sales channel, customer, shoe & size, then record payment"
        actions={<>
          {terminalId && <Badge tone="muted">Register active</Badge>}
          {shiftId ? <Badge tone="success">Shift open</Badge> : <Badge tone="warning">No shift open</Badge>}
        </>}
      />

      {/* Balanced 50:50 Two-Column POS Grid */}
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(auto-fit, minmax(420px, 1fr))',
          gap: 16,
          alignItems: 'start',
        }}
      >
        {/* LEFT 50%: Barcode / Search + Product Grid + Explicit Shoe Size Selector */}
        <section style={{ display: 'grid', gap: 12 }}>
          <div className="card" style={{ padding: 14, display: 'grid', gap: 10 }}>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              <Field label="Barcode / QR Scan" hint="Scan QR or enter Product Code">
                <Input
                  id="pos-barcode"
                  value={barcode}
                  onChange={(e) => setBarcode(e.target.value)}
                  onKeyDown={(e) => { if (e.key === 'Enter') void onScan(barcode); }}
                  placeholder="Scan QR / code…"
                  autoFocus
                />
              </Field>
              <Field label="Product Search" hint="Name, Model, Code, or SKU">
                <Input
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search shoe…"
                />
              </Field>
            </div>
          </div>

          {/* Explicit SELECT SHOE SIZE panel when a product is selected */}
          {selectedProduct && (
            <div className="card" style={{ padding: 16, border: '2px solid #202124', borderRadius: 16 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 12, marginBottom: 12 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                  <ProductThumbnail mainImageId={selectedProduct.mainImageId} alt={selectedProduct.productName} size={56} />
                  <div>
                    <div style={{ fontWeight: 700, fontSize: 16 }}>{selectedProduct.productName}</div>
                    <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)' }}>
                      Model: <strong>{selectedProduct.modelName}</strong> · Code: <strong style={{ fontFamily: 'monospace' }}>{selectedProduct.productCode}</strong> · Origin: <strong>{selectedProduct.origin}</strong>
                    </div>
                  </div>
                </div>
                <Button small variant="ghost" onClick={() => { setSelectedProduct(null); setSelectedVariantId(''); }}>✕</Button>
              </div>

              <div style={{ fontSize: 12, fontWeight: 700, letterSpacing: '0.05em', color: '#202124', marginBottom: 8 }}>
                SELECT SHOE SIZE
              </div>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 12 }}>
                {(selectedProduct.variants ?? []).map((v: any) => {
                  const avail = Number(v.availableQty ?? 0);
                  const isOut = avail <= 0;
                  const isSelected = v.variantId === selectedVariantId;
                  return (
                    <button
                      key={v.variantId}
                      type="button"
                      disabled={isOut}
                      onClick={() => { setSelectedVariantId(v.variantId); setSelectedQty('1'); }}
                      style={{
                        padding: '8px 12px',
                        borderRadius: 10,
                        border: isSelected ? '2px solid #202124' : '1px solid var(--border)',
                        background: isSelected ? '#202124' : isOut ? '#F5F6F3' : '#FFFFFF',
                        color: isSelected ? '#D9FF00' : isOut ? 'var(--ink-muted)' : '#202124',
                        cursor: isOut ? 'not-allowed' : 'pointer',
                        fontSize: 12.5,
                        fontWeight: 600,
                        opacity: isOut ? 0.55 : 1,
                      }}
                    >
                      Size {v.sizeValue} ({v.packaging === 'WITHOUT_BOX' ? 'No Box' : 'Box'}) — {isOut ? 'Out of Stock' : `${avail} Avail`}
                    </button>
                  );
                })}
              </div>

              {activeVariant && (
                <div style={{
                  display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', flexWrap: 'wrap', gap: 10,
                  padding: 12, borderRadius: 12, background: '#F5F6F3',
                }}>
                  <div style={{ fontSize: 12.5 }}>
                    <div>Price: <strong>{formatInr(Number(activeVariant.sellingPrice ?? 0))}</strong> · Available: <strong>{activeVariant.availableQty} pairs</strong></div>
                    {(activeVariant.locations ?? []).length > 0 && (
                      <div style={{ color: 'var(--ink-muted)', marginTop: 2 }}>
                        Location: {(activeVariant.locations ?? []).map((l: any) => `${l.warehouseName} > ${l.rackCode || '-'} > ${l.shelfCode || '-'} (${l.qty})`).join(', ')}
                      </div>
                    )}
                  </div>
                  <div style={{ display: 'flex', gap: 8, alignItems: 'flex-end' }}>
                    <Field label="Qty">
                      <Input
                        type="number"
                        min={1}
                        max={Number(activeVariant.availableQty)}
                        value={selectedQty}
                        onChange={(e) => setSelectedQty(e.target.value)}
                        style={{ width: 80 }}
                      />
                    </Field>
                    <Button
                      type="button"
                      disabled={Number(selectedQty) < 1 || Number(selectedQty) > Number(activeVariant.availableQty)}
                      onClick={() => {
                        addVariantQty(activeVariant.variantId, Number(activeVariant.sellingPrice ?? 0), Number(selectedQty));
                        toast('success', `Added Size ${activeVariant.sizeValue} × ${selectedQty}`);
                      }}
                    >
                      Add to Bill
                    </Button>
                  </div>
                </div>
              )}
            </div>
          )}

          {catalogQ.isLoading && <Spinner />}
          {catalogQ.isError && <ErrorState message={(catalogQ.error as Error).message} />}
          {!catalogQ.isLoading && !catalogQ.isError && (catalogQ.data?.length ?? 0) === 0 && (
            <EmptyState title="No products match" description="Add a product in Catalogue or adjust your search." />
          )}

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(220px, 1fr))', gap: 10 }}>
            {(catalogQ.data ?? []).map((p: any) => {
              const totalPairs = Number(p.totalAvailablePairs ?? 0);
              const isSelected = selectedProduct?.productId === p.productId;
              return (
                <button
                  key={p.productId}
                  type="button"
                  onClick={() => {
                    setSelectedProduct(p);
                    const firstAvail = (p.variants ?? []).find((v: any) => Number(v.availableQty) > 0);
                    setSelectedVariantId(firstAvail?.variantId ?? '');
                    setSelectedQty('1');
                  }}
                  className="card card-interactive"
                  style={{
                    padding: 12,
                    textAlign: 'left',
                    cursor: 'pointer',
                    borderRadius: 14,
                    border: isSelected ? '2px solid #202124' : '1px solid var(--border)',
                  }}
                >
                  <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
                    <ProductThumbnail mainImageId={p.mainImageId} alt={p.productName} size={44} />
                    <div style={{ minWidth: 0, flex: 1 }}>
                      <div style={{ fontWeight: 700, fontSize: 13.5, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{p.productName}</div>
                      <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
                        {p.productCode} · {p.origin}
                      </div>
                    </div>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 8 }}>
                    <span style={{ fontSize: 11.5, color: 'var(--ink-secondary)' }}>
                      {(p.variants ?? []).length} sizes
                    </span>
                    <Badge tone={totalPairs > 5 ? 'success' : totalPairs > 0 ? 'warning' : 'danger'}>
                      {totalPairs} pairs
                    </Badge>
                  </div>
                </button>
              );
            })}
          </div>
        </section>

        {/* RIGHT 50%: Sales Channel, Customer, Current Bill & Inline Payment Details */}
        <section style={{ display: 'grid', gap: 12, position: 'sticky', top: 12 }}>
          <div className="card" style={{ padding: 14, display: 'grid', gap: 10 }}>
            <Field label="Sales Channel" required>
              <Select value={salesChannel} onChange={(e) => setSalesChannel(e.target.value)}>
                {SALES_CHANNELS.map(([k, label]) => <option key={k} value={k}>{label}</option>)}
              </Select>
            </Field>

            <Field label="Find Existing Customer" hint="Type name or mobile to reuse existing customer">
              <Input
                value={customerSearch}
                onChange={(e) => setCustomerSearch(e.target.value)}
                placeholder="Search saved customers…"
              />
            </Field>
            {(custQ.data ?? []).length > 0 && customerSearch.trim().length >= 2 && (
              <div style={{ border: '1px solid var(--border)', borderRadius: 10, maxHeight: 140, overflowY: 'auto', background: '#F8F9F6' }}>
                {(custQ.data ?? []).map((c: any) => (
                  <button
                    key={c.id}
                    type="button"
                    onClick={() => {
                      setCustomer({
                        name: c.name || '',
                        mobile: c.mobile || '',
                        address: c.address || '',
                        city: c.city || '',
                        village: '',
                        state: c.state || '',
                        pincode: c.pincode || '',
                        gstin: c.gstin || '',
                      });
                      setCustomerSearch('');
                    }}
                    style={{
                      display: 'flex', justifyContent: 'space-between', width: '100%', padding: '7px 10px',
                      background: 'none', border: 'none', borderBottom: '1px solid var(--border)', cursor: 'pointer', textAlign: 'left', fontSize: 12.5,
                    }}
                  >
                    <strong>{c.name}</strong>
                    <span>{c.mobile} {c.city ? `· ${c.city}` : ''}</span>
                  </button>
                ))}
              </div>
            )}

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
              <Field label="Customer / Buyer Name" required={hasCreditMethod}>
                <Input value={customer.name} onChange={(e) => setCustomer({ ...customer, name: e.target.value })} placeholder="Walk-in / Buyer" />
              </Field>
              <Field label="Mobile Number" required={hasCreditMethod}>
                <Input value={customer.mobile} onChange={(e) => setCustomer({ ...customer, mobile: e.target.value })} placeholder="10-digit mobile" />
              </Field>
              <Field label="City / Village">
                <Input value={customer.city} onChange={(e) => setCustomer({ ...customer, city: e.target.value })} placeholder="City or Locality" />
              </Field>
              <Field label="Address">
                <Input value={customer.address} onChange={(e) => setCustomer({ ...customer, address: e.target.value })} placeholder="Full address" />
              </Field>
            </div>
            <details>
              <summary style={{ fontSize: 12, color: 'var(--ink-secondary)', cursor: 'pointer' }}>More fields (Village, State, PIN, GSTIN)</summary>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginTop: 8 }}>
                <Field label="Village / Locality"><Input value={customer.village} onChange={(e) => setCustomer({ ...customer, village: e.target.value })} /></Field>
                <Field label="State"><Input value={customer.state} onChange={(e) => setCustomer({ ...customer, state: e.target.value })} /></Field>
                <Field label="PIN Code"><Input value={customer.pincode} onChange={(e) => setCustomer({ ...customer, pincode: e.target.value })} /></Field>
                <Field label="GSTIN"><Input value={customer.gstin} onChange={(e) => setCustomer({ ...customer, gstin: e.target.value })} /></Field>
              </div>
            </details>
          </div>

          <div className="card" style={{ padding: 14 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
              <b>Current Bill ({items.length})</b>
              {cartId && <Button small variant="secondary" disabled={!hasPermission('POS_HOLD_SALE') || upsert.isPending}
                onClick={() => cartApi.hold(cartId).then(() => { setCartId(''); toast('info', 'Bill held'); })}>Hold</Button>}
            </div>

            {items.length === 0 && <EmptyState title="Cart empty" description="Select a product and shoe size on the left." />}
            {items.map((i) => (
              <div key={i.variantId} style={{ display: 'grid', gridTemplateColumns: '1fr auto auto auto', gap: 8, alignItems: 'center', padding: '7px 0', borderBottom: '1px solid var(--border)' }}>
                <div>
                  <div style={{ fontWeight: 600, fontSize: 13 }}>{i.productName}</div>
                  <div style={{ fontSize: 11.5, color: 'var(--ink-secondary)' }}>
                    {i.sku} · Size <strong>{i.sizeValue}</strong> · {formatInr(i.unitPrice)}
                    {i.discountPercent > 0 && <> · −{i.discountPercent}%</>}
                  </div>
                </div>
                <Input type="number" min="1" step="1" style={{ width: 64 }} value={i.qty}
                  onChange={(e) => setQty(i.variantId, Number(e.target.value))} />
                <b style={{ minWidth: 72, textAlign: 'right' }}>{formatInr(i.unitPrice * (1 - i.discountPercent / 100) * i.qty)}</b>
                <Button small variant="ghost" onClick={() => setQty(i.variantId, 0)}>✕</Button>
              </div>
            ))}

            <div style={{ marginTop: 10, display: 'grid', gap: 8 }}>
              <Field label="Invoice Discount (₹)">
                <Input type="number" min="0" step="0.01" value={invoiceDiscountAmount}
                  onChange={(e) => setInvoiceDiscountAmount(e.target.value)} />
              </Field>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13 }}>
                <span>Subtotal</span><b>{formatInr(subtotal)}</b>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700, fontSize: 16 }}>
                <span>Total Invoice Amount</span><span>{formatInr(grand)}</span>
              </div>
            </div>

            {/* Dedicated Inline PAYMENT DETAILS Section */}
            <div style={{ marginTop: 14, paddingTop: 14, borderTop: '1px solid var(--border)', display: 'grid', gap: 10 }}>
              <div style={{ fontSize: 12, fontWeight: 700, letterSpacing: '0.05em', color: '#202124' }}>
                PAYMENT DETAILS
              </div>
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                {PAYMENT_METHODS.map((pm) => {
                  const active = payEntries[0]?.method === pm.key && payEntries.length === 1;
                  return (
                    <Button
                      key={pm.key}
                      type="button"
                      small
                      variant={active ? 'primary' : 'secondary'}
                      onClick={() => {
                        if (pm.key === 'CREDIT') {
                          setPayAutoSync(false);
                          setPayEntries([{ method: 'CREDIT', amount: 0 }]);
                        } else {
                          setPayAutoSync(true);
                          setPayEntries([{ method: pm.key, amount: Number(grand.toFixed(2)) }]);
                        }
                      }}
                    >
                      {pm.label}
                    </Button>
                  );
                })}
              </div>

              {payEntries.map((entry, idx) => (
                <div key={idx} style={{ display: 'grid', gridTemplateColumns: '130px 1fr 1fr auto', gap: 8, alignItems: 'end', background: '#F8F9F6', padding: 8, borderRadius: 10 }}>
                  <Field label="Method">
                    <Select
                      value={entry.method}
                      onChange={(e) => {
                        const m = e.target.value as PaymentRequest['method'];
                        setPayAutoSync(false);
                        setPayEntries((prev) => prev.map((p, i) => i === idx ? { ...p, method: m, amount: m === 'CREDIT' ? 0 : p.amount } : p));
                      }}
                    >
                      {PAYMENT_METHODS.map((pm) => <option key={pm.key} value={pm.key}>{pm.label}</option>)}
                    </Select>
                  </Field>
                  <Field label="Amount Received (₹)">
                    <Input
                      type="text"
                      inputMode="decimal"
                      disabled={entry.method === 'CREDIT'}
                      value={entry.method === 'CREDIT' ? '0' : String(entry.amount ?? '')}
                      onWheel={(e) => e.currentTarget.blur()}
                      onKeyDown={(e) => {
                        if (e.key === 'ArrowUp' || e.key === 'ArrowDown') e.preventDefault();
                      }}
                      onChange={(e) => {
                        const raw = e.target.value;
                        if (raw !== '' && !/^\d*(\.\d{0,2})?$/.test(raw)) return;
                        setPayAutoSync(false);
                        setPayEntries((prev) => prev.map((p, i) => i === idx ? { ...p, amount: raw === '' ? 0 : Number(raw) } : p));
                      }}
                    />
                  </Field>
                  {entry.method === 'CREDIT' ? (
                    <Field label="Due Date">
                      <Input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
                    </Field>
                  ) : (
                    <Field label="Txn / Reference ID">
                      <Input
                        value={entry.txnId ?? entry.referenceNo ?? ''}
                        placeholder="Optional"
                        onChange={(e) => setPayEntries((prev) => prev.map((p, i) => i === idx
                          ? (entry.method === 'UPI' ? { ...p, txnId: e.target.value } : { ...p, referenceNo: e.target.value })
                          : p))}
                      />
                    </Field>
                  )}
                  {payEntries.length > 1 && (
                    <Button small variant="ghost" onClick={() => setPayEntries((prev) => prev.filter((_, i) => i !== idx))}>✕</Button>
                  )}
                </div>
              ))}

              {payEntries.length < 3 && (
                <Button
                  type="button"
                  small
                  variant="ghost"
                  onClick={() => {
                    setPayAutoSync(false);
                    setPayEntries((prev) => [...prev, { method: 'UPI', amount: Math.max(0, Number((grand - receivedNow).toFixed(2))) }]);
                  }}
                >
                  + Split Payment
                </Button>
              )}

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 8, background: '#202124', color: '#fff', padding: '10px 12px', borderRadius: 10, fontSize: 12.5 }}>
                <div>
                  <div style={{ color: '#A8AEA7', fontSize: 11 }}>Amount Received</div>
                  <strong style={{ color: '#D9FF00' }}>{formatInr(receivedNow)}</strong>
                </div>
                <div>
                  <div style={{ color: '#A8AEA7', fontSize: 11 }}>Remaining Balance</div>
                  <strong>{formatInr(remainingBalance)}</strong>
                </div>
                <div>
                  <div style={{ color: '#A8AEA7', fontSize: 11 }}>Payment Status</div>
                  <strong>{computedPayStatus}</strong>
                </div>
              </div>

              {hasCreditMethod && creditNeedsCustomer && (
                <div role="alert" style={{ background: 'var(--danger-soft)', color: 'var(--danger)', padding: '8px 10px', borderRadius: 8, fontSize: 12 }}>
                  Enter Customer Name and Mobile Number above for Credit / Pay Later sales.
                </div>
              )}

              <Button
                type="button"
                disabled={!canComplete}
                onClick={() => checkout.mutate(payEntries.map((e) => ({ ...e, amount: Number(e.amount || 0) })))}
              >
                {checkout.isPending ? 'Completing Sale…' : 'Collect Payment / Complete Sale'}
              </Button>
            </div>
          </div>

          {(held.data?.length ?? 0) > 0 && (
            <div className="card" style={{ padding: 12 }}>
              <b style={{ fontSize: 13 }}>Held bills</b>
              {held.data!.map((h) => (
                <div key={h.id} style={{ display: 'flex', justifyContent: 'space-between', padding: '4px 0' }}>
                  <span style={{ fontSize: 13 }}>{h.items.length} items · {formatInr(h.estimatedTotal)}</span>
                  <Button small variant="secondary" disabled={!hasPermission('POS_RESUME_SALE')}
                    onClick={() => cartApi.resume(h.id).then(() => { setCartId(h.id); toast('info', 'Bill resumed'); })}>Resume</Button>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>

      {invoice && <InvoiceModal sale={invoice} onClose={() => setInvoice(null)} />}
    </div>
  );
}

function toReq(i: CartView['items'][number]) {
  return { variantId: i.variantId, qty: i.qty, unitPrice: i.unitPrice, discountPercent: i.discountPercent };
}

/** POS-005 payment modal: retained for compatibility with other routes. */
export function PaymentModal({ payable, onClose, onCollect }: {
  cart: CartView; payable: number; onClose: () => void; onCollect: (payments: PaymentRequest[]) => void;
}) {
  const [entries, setEntries] = useState<PaymentRequest[]>([{ method: 'CASH', amount: payable, tenderedAmount: payable }]);
  const applied = entries.reduce((s, e) => s + (Number(e.amount) || 0), 0);
  const collectedNow = entries.filter((e) => e.method !== 'COD' && e.method !== 'CREDIT').reduce((s, e) => s + (Number(e.amount) || 0), 0);
  const remainingDue = Math.max(0, payable - collectedNow);
  const valid = applied >= 0 && applied <= payable;
  const setEntry = (idx: number, patch: Partial<PaymentRequest>) =>
    setEntries((p) => p.map((e, i) => (i === idx ? { ...e, ...patch } : e)));

  return (
    <Modal open title={`Collect ${formatInr(payable)}`} onClose={onClose} width={580}>
      <div style={{ display: 'grid', gap: 10 }}>
        {entries.map((e, idx) => (
          <div key={idx} className="card" style={{ padding: 10, display: 'grid', gridTemplateColumns: '140px 1fr 1fr auto', gap: 8, alignItems: 'end' }}>
            <Field label="Method">
              <Select value={e.method} onChange={(ev) => setEntry(idx, { method: ev.target.value as PaymentRequest['method'] })}>
                {PAYMENT_METHODS.map((pm) => <option key={pm.key} value={pm.key}>{pm.label}</option>)}
              </Select>
            </Field>
            <Field label="Amount (₹)">
              <Input
                type="text"
                inputMode="decimal"
                value={String(e.amount ?? '')}
                onWheel={(ev) => ev.currentTarget.blur()}
                onKeyDown={(ev) => {
                  if (ev.key === 'ArrowUp' || ev.key === 'ArrowDown') ev.preventDefault();
                }}
                onChange={(ev) => {
                  const raw = ev.target.value;
                  if (raw !== '' && !/^\d*(\.\d{0,2})?$/.test(raw)) return;
                  setEntry(idx, { amount: raw === '' ? 0 : Number(raw) });
                }}
              />
            </Field>
            <Field label="Reference / Txn ID">
              <Input value={e.txnId ?? e.referenceNo ?? ''} placeholder="Optional"
                onChange={(ev) => setEntry(idx, e.method === 'UPI' ? { txnId: ev.target.value } : { referenceNo: ev.target.value })} />
            </Field>
            <Button small variant="ghost" onClick={() => setEntries((p) => p.filter((_, i) => i !== idx))} disabled={entries.length === 1}>✕</Button>
          </div>
        ))}
        <div style={{ display: 'flex', justifyContent: 'space-between' }}>
          <span>Received: <b>{formatInr(collectedNow)}</b></span>
          <span>Remaining Due: <b>{formatInr(remainingDue)}</b></span>
        </div>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button variant="secondary" onClick={onClose}>Cancel</Button>
          <Button disabled={!valid} onClick={() => onCollect(entries)}>Collect Payment / Complete Sale</Button>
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
        <div style={{ textAlign: 'center', borderBottom: '2px solid #202124', paddingBottom: 8 }}>
          <div style={{ fontWeight: 800, fontSize: '1.2em', color: '#202124' }}>GELAX ERP</div>
          <div style={{ fontSize: '0.85em', color: '#555' }}>Powered by Geeta Laxmi Enterprise</div>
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
          <div>Status: {sale.paymentStatus} · Paid: {formatInr(sale.paidTotal)}</div>
          {sale.payments.length > 0 && <div>Payment: {sale.payments.map((p) => `${p.method} ${formatInr(p.amount)} (${p.status})`).join(' + ')}</div>}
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
