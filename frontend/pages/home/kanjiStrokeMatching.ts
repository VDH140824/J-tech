export type StrokePoint = { x: number; y: number };
type MeasuredStroke = { length: number; evenlySpaced: StrokePoint[] };

const samples = 24;
const distance = (a: StrokePoint, b: StrokePoint) =>
  Math.hypot(a.x - b.x, a.y - b.y);

function measure(points: StrokePoint[]): MeasuredStroke {
  const offsets = [0];
  for (let i = 1; i < points.length; i++) {
    offsets.push(offsets[i - 1] + distance(points[i - 1], points[i]));
  }
  const length = offsets[offsets.length - 1];
  let segment = 1;
  const evenlySpaced = Array.from({ length: samples }, (_, i) => {
    if (!length) return points[0];
    const offset = (length * i) / (samples - 1);
    while (segment < points.length - 1 && offsets[segment] < offset) segment++;
    const from = points[segment - 1];
    const to = points[segment];
    const fraction =
      (offset - offsets[segment - 1]) /
      (offsets[segment] - offsets[segment - 1] || 1);
    return {
      x: from.x + (to.x - from.x) * fraction,
      y: from.y + (to.y - from.y) * fraction,
    };
  });
  return { length, evenlySpaced };
}

export function measureStrokeTemplate(path: SVGPathElement): MeasuredStroke {
  const length = path.getTotalLength();
  const evenlySpaced = Array.from({ length: samples }, (_, i) =>
    path.getPointAtLength((length * i) / (samples - 1)),
  );
  return { length, evenlySpaced };
}

function strokeDirectionErrors(
  written: StrokePoint[],
  reference: StrokePoint[],
) {
  let forward = 0;
  let backward = 0;
  for (let i = 0; i < samples; i++) {
    forward += distance(written[i], reference[i]);
    backward += distance(written[i], reference[samples - 1 - i]);
  }
  return { forward: forward / samples, backward: backward / samples };
}

function strokeError(written: StrokePoint[], reference: StrokePoint[]) {
  const { forward, backward } = strokeDirectionErrors(written, reference);
  return Math.min(forward, backward);
}

function bounds(strokes: StrokePoint[][]) {
  let left = Infinity;
  let right = -Infinity;
  let top = Infinity;
  let bottom = -Infinity;
  for (const stroke of strokes) {
    for (const { x, y } of stroke) {
      left = Math.min(left, x);
      right = Math.max(right, x);
      top = Math.min(top, y);
      bottom = Math.max(bottom, y);
    }
  }
  return {
    x: (left + right) / 2,
    y: (top + bottom) / 2,
    size: Math.max(right - left, bottom - top),
  };
}

function normalize(points: StrokePoint[], box: ReturnType<typeof bounds>) {
  const size = box.size || 1;
  return points.map(({ x, y }) => ({
    x: (x - box.x) / size,
    y: (y - box.y) / size,
  }));
}

export function matchKanjiStroke(
  points: StrokePoint[],
  templates: MeasuredStroke[],
  previous: StrokePoint[][],
) {
  if (points.length < 2) return "tap";
  const written = measure(points);
  if (written.length < 2) return "tap";

  const index = previous.length;
  const expected = templates[index].evenlySpaced;
  let aligned = written.evenlySpaced;
  if (index > 0) {
    const drawnBounds = bounds(previous);
    const referenceBounds = bounds(
      templates.slice(0, index).map((stroke) => stroke.evenlySpaced),
    );
    aligned = aligned.map(({ x, y }) => ({
      x: x + referenceBounds.x - drawnBounds.x,
      y: y + referenceBounds.y - drawnBounds.y,
    }));
  }

  // Reject an order error only when the stroke clearly fits a different template.
  const expectedError = Math.min(
    strokeError(aligned, expected),
    strokeError(written.evenlySpaced, expected),
  );
  const wrongOrder = templates.some(({ evenlySpaced }, otherIndex) => {
    if (otherIndex === index) return false;
    const otherError = Math.min(
      strokeError(aligned, evenlySpaced),
      strokeError(written.evenlySpaced, evenlySpaced),
    );
    const separation = strokeError(expected, evenlySpaced);
    return (
      otherError <= Math.min(9, separation * 0.4) &&
      otherError + 5 < expectedError
    );
  });
  if (wrongOrder) return "order";

  // Compare directions independently of the size and position of this stroke.
  const writtenShape = normalize(
    written.evenlySpaced,
    bounds([written.evenlySpaced]),
  );
  const expectedShape = normalize(expected, bounds([expected]));
  const { forward, backward } = strokeDirectionErrors(
    writtenShape,
    expectedShape,
  );
  return backward <= 0.3 && backward + 0.08 < forward ? "direction" : "correct";
}

export function matchesKanjiCharacter(
  strokes: StrokePoint[][],
  templates: MeasuredStroke[],
) {
  if (!strokes.length || strokes.length !== templates.length) return false;

  const written = strokes.map((stroke) => measure(stroke).evenlySpaced);
  const reference = templates.map((stroke) => stroke.evenlySpaced);
  const drawnBounds = bounds(written);
  const referenceBounds = bounds(reference);
  if (drawnBounds.size < Math.max(2, referenceBounds.size * 0.25)) return false;

  // Fit both characters into the same square while preserving their proportions.
  const errors = written.map((stroke, i) =>
    strokeError(
      normalize(stroke, drawnBounds),
      normalize(reference[i], referenceBounds),
    ),
  );
  const average = errors.reduce((sum, error) => sum + error, 0) / errors.length;
  return average <= 0.16 && Math.max(...errors) <= 0.28;
}
