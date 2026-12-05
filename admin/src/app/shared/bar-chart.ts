import { Component, computed, input, signal } from '@angular/core';

export interface BarPoint {
  label: string;
  value: number;
}

/**
 * Single-series daily bar chart (inline SVG). One hue (the brand colour), thin bars with a
 * rounded top anchored to the baseline, a recessive grid, and a hover tooltip per bar.
 * A single series needs no legend; the card title names it.
 */
@Component({
  selector: 'app-bar-chart',
  template: `
    <div class="chart" (mouseleave)="hover.set(null)">
      <div class="plot">
        <!-- Axis text is HTML (not SVG) so it never stretches with the chart width. -->
        @for (t of ticks(); track t.y) {
          <span class="y-label" [style.top.%]="(t.y / plotBottom) * 100">{{ t.label }}</span>
        }
        <svg [attr.viewBox]="'0 0 ' + width + ' ' + plotBottom" preserveAspectRatio="none" role="img"
             [attr.aria-label]="ariaLabel()">
          @for (t of ticks(); track t.y) {
            <line x1="0" [attr.x2]="width" [attr.y1]="t.y" [attr.y2]="t.y" class="grid" [class.base]="t.y === plotBottom"
                  vector-effect="non-scaling-stroke" />
          }
          @for (b of bars(); track b.i) {
            <rect [attr.x]="b.hitX" y="0" [attr.width]="b.hitW" [attr.height]="plotBottom" fill="transparent"
                  (mouseenter)="hover.set(b.i)" />
            <path [attr.d]="b.path" class="bar" [class.active]="hover() === b.i" (mouseenter)="hover.set(b.i)" />
          }
        </svg>
        @if (hover() !== null) {
          <div class="tip" [style.left.%]="tipLeft()">
            <div class="muted small">{{ points()[hover()!].label }}</div>
            <strong>{{ format()(points()[hover()!].value) }}</strong>
          </div>
        }
      </div>
      <div class="x-axis">
        @for (l of xLabels(); track l.x) {
          <span [style.left.%]="(l.x / width) * 100">{{ l.label }}</span>
        }
      </div>
    </div>
  `,
  styles: `
    .chart { position: relative; padding-left: 44px; }
    .plot { position: relative; height: 160px; }
    svg { width: 100%; height: 100%; display: block; overflow: visible; }
    .grid { stroke: var(--border); stroke-width: 1; stroke-dasharray: 3 4; }
    .grid.base { stroke-dasharray: none; }
    .y-label { position: absolute; left: -44px; width: 38px; text-align: right; transform: translateY(-50%);
      font-size: 11px; color: var(--text-muted); font-variant-numeric: tabular-nums; }
    .x-axis { position: relative; height: 22px; margin-top: 6px; }
    .x-axis span { position: absolute; transform: translateX(-50%); font-size: 11px; color: var(--text-muted);
      white-space: nowrap; }
    .bar { fill: var(--brand); opacity: 0.8; transition: opacity .12s; }
    .bar.active { opacity: 1; }
    .tip {
      position: absolute; top: -8px; transform: translate(-50%, -100%); pointer-events: none;
      background: var(--text); color: var(--surface); border-radius: var(--radius-sm);
      padding: 6px 12px; box-shadow: var(--shadow-hover); white-space: nowrap; font-size: 12px;
    }
    .tip .muted { color: inherit; opacity: .7; }
  `,
})
export class BarChart {
  readonly points = input.required<BarPoint[]>();
  readonly ariaLabel = input('Bar chart');
  readonly format = input<(v: number) => string>((v) => String(v));

  readonly width = 600;
  readonly height = 170;
  readonly padLeft = 0;
  readonly plotTop = 6;
  readonly plotBottom = 150;
  readonly hover = signal<number | null>(null);

  private readonly max = computed(() => {
    const m = Math.max(0, ...this.points().map((p) => p.value));
    if (m <= 0) return 1;
    const mag = Math.pow(10, Math.floor(Math.log10(m)));
    return Math.ceil(m / mag) * mag;
  });

  readonly ticks = computed(() => {
    const max = this.max();
    return [0, 0.5, 1].map((f) => ({
      y: this.plotBottom - f * (this.plotBottom - this.plotTop),
      label: this.format()(Math.round(max * f * 100) / 100),
    }));
  });

  readonly bars = computed(() => {
    const pts = this.points();
    const slot = (this.width - this.padLeft) / Math.max(pts.length, 1);
    const w = Math.max(2, Math.min(18, slot - 2)); // ≥2px gap between bars
    const max = this.max();
    return pts.map((p, i) => {
      const x = this.padLeft + i * slot + (slot - w) / 2;
      const h = (p.value / max) * (this.plotBottom - this.plotTop);
      const r = Math.min(4, w / 2, h);
      const top = this.plotBottom - h;
      // Rounded top corners, square at the baseline.
      const path = h <= 0 ? '' :
        `M${x},${this.plotBottom} V${top + r} Q${x},${top} ${x + r},${top} H${x + w - r} Q${x + w},${top} ${x + w},${top + r} V${this.plotBottom} Z`;
      return { i, path, hitX: this.padLeft + i * slot, hitW: slot };
    });
  });

  readonly xLabels = computed(() => {
    const pts = this.points();
    const slot = (this.width - this.padLeft) / Math.max(pts.length, 1);
    const every = Math.ceil(pts.length / 6);
    return pts
      .map((p, i) => ({ i, label: p.label, x: this.padLeft + i * slot + slot / 2 }))
      .filter((p) => p.i % every === 0 || p.i === pts.length - 1);
  });

  tipLeft(): number {
    const i = this.hover() ?? 0;
    const slot = (this.width - this.padLeft) / Math.max(this.points().length, 1);
    return ((this.padLeft + i * slot + slot / 2) / this.width) * 100;
  }
}
