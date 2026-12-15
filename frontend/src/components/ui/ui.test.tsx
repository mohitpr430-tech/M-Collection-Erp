import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { StatusBadge, EmptyState, Pagination, Badge } from './index';

describe('design-system primitives', () => {
  it('StatusBadge maps statuses to tones', () => {
    render(<StatusBadge status="ACTIVE" />);
    const el = screen.getByText('ACTIVE');
    expect(el.className).toContain('success');
  });

  it('StatusBadge marks draft as warning', () => {
    render(<StatusBadge status="DRAFT" />);
    expect(screen.getByText('DRAFT').className).toContain('warning');
  });

  it('EmptyState renders title, description and action', () => {
    render(<EmptyState title="No products" description="Create your first product" action={<button>Add</button>} />);
    expect(screen.getByText('No products')).toBeInTheDocument();
    expect(screen.getByText('Create your first product')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add' })).toBeInTheDocument();
  });

  it('Badge renders tone class', () => {
    render(<Badge tone="danger">FAILED</Badge>);
    expect(screen.getByText('FAILED').className).toContain('danger');
  });

  it('Pagination computes page boundaries', () => {
    render(<Pagination page={0} size={12} totalElements={30} onPage={() => {}} />);
    expect(screen.getByText(/of 30/)).toBeInTheDocument();
    expect(screen.getByText(/Page 1 \/ 3/)).toBeInTheDocument();
  });

  it('Pagination hides itself when empty', () => {
    const { container } = render(<Pagination page={0} size={12} totalElements={0} onPage={() => {}} />);
    expect(container).toBeEmptyDOMElement();
  });
});
