import { TestBed } from '@angular/core/testing';

import { BarChart } from './shared/bar-chart';
import {
  REVIEW_TARGET_HOURS, StatusBadge, WaitingTag, inr, isOverdue, km, shortPlace, statusOptions, waitingFor,
} from './shared/ui';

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

describe('review queue waiting time', () => {
  const now = new Date('2026-12-14T12:00:00Z');
  const hoursAgo = (h: number) => new Date(now.getTime() - h * 3_600_000).toISOString();

  it('shows hours, then days after two days', () => {
    expect(waitingFor(hoursAgo(0.5), now)).toBe('under 1 h');
    expect(waitingFor(hoursAgo(5), now)).toBe('5 h');
    expect(waitingFor(hoursAgo(30), now)).toBe('30 h');
    expect(waitingFor(hoursAgo(72), now)).toBe('3 d');
  });

  it('is overdue only after the review target', () => {
    expect(isOverdue(hoursAgo(REVIEW_TARGET_HOURS - 1), now)).toBe(false);
    expect(isOverdue(hoursAgo(REVIEW_TARGET_HOURS + 1), now)).toBe(true);
  });

  it('turns red when overdue', async () => {
    await TestBed.configureTestingModule({ imports: [WaitingTag] }).compileComponents();
    const fixture = TestBed.createComponent(WaitingTag);
    fixture.componentRef.setInput('since', new Date(Date.now() - 30 * 3_600_000).toISOString());
    await fixture.whenStable();
    const el = fixture.nativeElement.querySelector('span') as HTMLElement;
    expect(el.textContent?.trim()).toBe('Waiting 30 h');
    expect(el.className).toContain('overdue');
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
