import { TestBed } from '@angular/core/testing';

import { BarChart } from './shared/bar-chart';
import { StatusBadge, inr, km, shortPlace, statusOptions } from './shared/ui';

describe('shared UI helpers', () => {
  it('formats money, distance and places', () => {
    expect(inr(1500)).toContain('1,500');
    expect(inr(null)).toBe('—');
    expect(km(850)).toBe('850 m');
    expect(km(12345)).toBe('12.3 km');
    expect(shortPlace('MG Road, Bengaluru, Karnataka')).toBe('MG Road');
  });

  it('builds filter options with an "All" choice first', () => {
    const o = statusOptions(['PENDING', 'IN_REVIEW']);
    expect(o[0]).toEqual({ value: '', label: 'All' });
    expect(o[2].label).toBe('In review');
  });
});

describe('StatusBadge', () => {
  it('shows a text label with a reserved tone', async () => {
    await TestBed.configureTestingModule({ imports: [StatusBadge] }).compileComponents();
    const fixture = TestBed.createComponent(StatusBadge);
    fixture.componentRef.setInput('status', 'REFUND_PENDING');
    await fixture.whenStable();
    const el = fixture.nativeElement.querySelector('span') as HTMLElement;
    expect(el.textContent).toBe('Refund pending');
    expect(el.className).toContain('warn');
  });
});

describe('BarChart', () => {
  it('draws one bar per non-zero point, anchored to the baseline', async () => {
    await TestBed.configureTestingModule({ imports: [BarChart] }).compileComponents();
    const fixture = TestBed.createComponent(BarChart);
    fixture.componentRef.setInput('points', [
      { label: 'a', value: 3 },
      { label: 'b', value: 0 },
      { label: 'c', value: 7 },
    ]);
    await fixture.whenStable();
    const bars = Array.from(fixture.nativeElement.querySelectorAll('path.bar')) as SVGPathElement[];
    const drawn = bars.filter((b) => (b.getAttribute('d') ?? '') !== '');
    expect(drawn.length).toBe(2);
    expect(drawn[0].getAttribute('d')).toContain('V150 Z');
  });
});
