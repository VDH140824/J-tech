export type StrokePoint = { x: number; y: number };

const samples = 24;
const distance = (a: StrokePoint, b: StrokePoint) => Math.hypot(a.x - b.x, a.y - b.y);

function measure(points: StrokePoint[]) {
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
    const fraction = (offset - offsets[segment - 1]) / (offsets[segment] - offsets[segment - 1] || 1);
    return { x: from.x + (to.x - from.x) * fraction, y: from.y + (to.y - from.y) * fraction };
  });
  return { length, evenlySpaced };
}

export function measureStrokeTemplate(path: SVGPathElement) {
  const length = path.getTotalLength();
  const evenlySpaced = Array.from({ length: samples }, (_, i) =>
    path.getPointAtLength((length * i) / (samples - 1)),
  );
  return { length, evenlySpaced };
}

function compare(written: ReturnType<typeof measure>, reference: ReturnType<typeof measure>, reverse = false) {
  const errors = written.evenlySpaced.map((point, i) =>
    distance(point, reference.evenlySpaced[reverse ? samples - 1 - i : i]),
  );
  const average = errors.reduce((sum, error) => sum + error, 0) / samples;
  const endpoint = Math.max(errors[0], errors[samples - 1]);
  const ratio = written.length / reference.length;
  
  return {
    average,
    matches: ratio >= 0.45 && ratio <= 1.6 && average <= 6 && endpoint <= 12 && Math.max(...errors) <= 15,
  };
}

export function matchKanjiStroke(points: StrokePoint[], templates: ReturnType<typeof measure>[], index: number) {
  const written = measure(points);
  if (written.length < 2) return "shape";

  const target = templates[index];
  const forward = compare(written, target);
  const backward = compare(written, target, true);
  const targetError = Math.min(
    forward.matches ? forward.average : Infinity,
    backward.matches ? backward.average : Infinity,
  );
  const otherStroke = templates.some((template, i) => {
    if (i === index) return false;
    const sameDirection = compare(written, template);
    const reverseDirection = compare(written, template, true);
    return [sameDirection, reverseDirection].some(
      (result) => result.matches && result.average + 2 < targetError,
    );
  });
  if (otherStroke) return "order";
  if (backward.matches && backward.average + 2 < forward.average) return "direction";
  if (forward.matches) return "correct";
  return backward.matches ? "direction" : "shape";
}
