type Size = { width: number; height: number };
type Target = Pick<DOMRectReadOnly, 'left' | 'top' | 'right' | 'bottom'>;
type Side = 'right' | 'left' | 'below' | 'above';

export type TourLayout = {
  spotlight: { x: number; y: number; radius: number } | null;
  pointer?: { x: number; top: number; pointsDown: boolean };
  left: number;
  top: number;
  maxHeight: number;
};

const EDGE = 12;
const GAP = 12;

function keepInside(position: number, viewSize: number, panelSize: number): number {
  return Math.max(EDGE, Math.min(position, viewSize - panelSize - EDGE));
}

export function layoutSearchTour(viewport: Size, panel: Size, target?: Target): TourLayout {
  const { width, height } = viewport;
  let panelHeight = Math.min(panel.height, Math.max(0, height - EDGE * 2));
  const centered = {
    spotlight: null,
    left: keepInside((width - panel.width) / 2, width, panel.width),
    top: keepInside((height - panelHeight) / 2, height, panelHeight),
    maxHeight: panelHeight
  };
  if (!target) return centered;

  const left = Math.max(0, target.left);
  const top = Math.max(0, target.top);
  const targetWidth = Math.min(width, target.right) - left;
  const targetHeight = Math.min(height, target.bottom) - top;
  if (targetWidth <= 0 || targetHeight <= 0) return centered;

  let radius = Math.min(88, Math.hypot(targetWidth, targetHeight) / 2 + 8, width * 0.28, height * 0.25);
  // On wide controls, keep the leading label inside the circle. The viewport clips
  // the circle at an edge rather than shifting it away from the actual control.
  const x = left + Math.min(targetWidth / 2, radius);
  const y = top + targetHeight / 2;
  const space: Record<Side, number> = {
    right: width - x - GAP - EDGE,
    left: x - GAP - EDGE,
    below: height - y - GAP - EDGE,
    above: y - GAP - EDGE
  };
  const narrow = width <= 640;
  const preferred: Side[] = narrow ? ['below', 'above'] : ['right', 'left', 'below', 'above'];
  const radiusLimit = (side: Side) => space[side] - (side === 'right' || side === 'left' ? panel.width : panelHeight);

  let side = preferred.find(candidate => radiusLimit(candidate) >= radius);
  if (!side) {
    const largestFit = Math.max(...preferred.map(radiusLimit));
    if (largestFit >= 20) {
      radius = Math.min(radius, largestFit);
      side = preferred.find(candidate => radiusLimit(candidate) >= radius);
    }
  }
  if (!side) {
    // Keep the sticky skip control visible. If the viewport cannot fit both
    // the panel and the highlight, use the centered panel without a cutout.
    side = space.below >= space.above ? 'below' : 'above';
    const minRadius = Math.min(radius, 20);
    if (space[side] < Math.min(panelHeight, 56) + minRadius) return centered;
    radius = Math.min(radius, Math.max(minRadius, space[side] - 160));
    panelHeight = Math.min(panelHeight, space[side] - radius);
  }

  const horizontal = side === 'left' || side === 'right';
  const panelLeft = narrow ? centered.left : horizontal
    ? (side === 'right' ? x + radius + GAP : x - radius - GAP - panel.width)
    : x - panel.width / 2;
  const panelTop = horizontal
    ? y - panelHeight / 2
    : (side === 'below' ? y + radius + GAP : y - radius - GAP - panelHeight);
  const placedLeft = keepInside(panelLeft, width, panel.width);
  const placedTop = keepInside(panelTop, height, panelHeight);
  const pointsDown = side === 'above';
  const clearance = pointsDown ? y - radius - placedTop - panelHeight : placedTop - y - radius;
  const pointerX = Math.max(placedLeft + 16, Math.min(x, placedLeft + panel.width - 16));
  return {
    spotlight: { x, y, radius },
    pointer: narrow && clearance >= 9 && Math.abs(pointerX - x) < radius ? {
      x: pointerX,
      top: pointsDown ? placedTop + panelHeight - 1 : placedTop - 8,
      pointsDown
    } : undefined,
    left: placedLeft,
    top: placedTop,
    maxHeight: panelHeight
  };
}
