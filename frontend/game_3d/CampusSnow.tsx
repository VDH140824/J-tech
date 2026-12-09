import { useEffect, useMemo } from "react";
import { useFrame } from "@react-three/fiber";
import { useRapier } from "@react-three/rapier";
import { BufferAttribute, BufferGeometry, DynamicDrawUsage, MathUtils, type Box3 } from "three";

const FLAKE_COUNT = 1020;
const RADIUS = 17;
const WIDTH = RADIUS * 2;
const CELL_SIZE = 0.65;
const COLUMNS_PER_FRAME = 80;
const DOWN = { x: 0, y: -1, z: 0 };
const COLUMN_PROBES = [[0.5, 0.5], [0.08, 0.08], [0.92, 0.08], [0.08, 0.92], [0.92, 0.92]];

const VERTEX_SHADER = `
  uniform float pixelRatio;
  attribute float flakeSize;
  varying float opacity;

  void main() {
    vec4 viewPosition = modelViewMatrix * vec4(position, 1.0);
    float distanceFromCamera = length(viewPosition.xyz);
    float nearFade = smoothstep(0.7, 2.0, distanceFromCamera);
    float farFade = 1.0 - smoothstep(13.5, 17.0, distanceFromCamera);
    opacity = nearFade * farFade * (0.66 + 0.27 * flakeSize);
    gl_PointSize = pixelRatio * clamp(45.0 * flakeSize / max(1.0, -viewPosition.z), 1.6, 9.0);
    gl_Position = projectionMatrix * viewPosition;
  }
`;

const FRAGMENT_SHADER = `
  varying float opacity;

  void main() {
    float distanceFromCenter = length(gl_PointCoord - vec2(0.5));
    float softEdge = 1.0 - smoothstep(0.17, 0.50, distanceFromCenter);
    gl_FragColor = vec4(0.97, 0.985, 1.0, opacity * softEdge);
  }
`;

export function CampusSnow({ bounds }: { bounds: Box3 }) {
  const { world, rapier } = useRapier();
  const field = useMemo(() => {
    const sizes = new Float32Array(FLAKE_COUNT);
    const flakes = Array.from({ length: FLAKE_COUNT }, (_, i) => {
      const seed = Math.random();
      sizes[i] = 0.55 + seed * 0.65;
      return {
        x: Math.random() * WIDTH, y: Math.random() * 18, z: Math.random() * WIDTH,
        speed: 0.85 + Math.random() * 0.9, seed,
      };
    });
    const position = new BufferAttribute(new Float32Array(FLAKE_COUNT * 3), 3).setUsage(DynamicDrawUsage);
    const geometry = new BufferGeometry();
    geometry.setAttribute("position", position);
    geometry.setAttribute("flakeSize", new BufferAttribute(sizes, 1));
    const ray = new rapier.Ray({ x: 0, y: bounds.max.y + 2, z: 0 }, DOWN);
    return { flakes, position, geometry, ray, columns: new Map<string, number>(), elapsed: 0, initialized: false };
  }, [bounds, rapier]);
  const uniforms = useMemo(() => ({ pixelRatio: { value: 1 } }), []);

  useEffect(() => () => field.geometry.dispose(), [field]);

  useFrame(({ camera, gl }, delta) => {
    const dt = Math.min(delta, 0.055);
    field.elapsed += dt;
    uniforms.pixelRatio.value = gl.getPixelRatio();
    const left = camera.position.x - RADIUS;
    const back = camera.position.z - RADIUS;
    const bottom = camera.position.y - 6;
    const top = camera.position.y + 12;
    const { flakes, columns, ray, position } = field;
    const fixed = rapier.QueryFilterFlags.ONLY_FIXED;
    const rayLength = ray.origin.y - bounds.min.y + 1;
    let columnBudget = COLUMNS_PER_FRAME;

    for (let i = 0; i < flakes.length; i++) {
      const flake = flakes[i];
      if (!field.initialized) {
        flake.x += left;
        flake.y += bottom;
        flake.z += back;
      }

      const wind = field.elapsed * 0.95 + flake.seed * Math.PI * 2;
      flake.x = left + MathUtils.euclideanModulo(flake.x - left + (0.55 + 0.3 * Math.sin(wind)) * dt, WIDTH);
      flake.z = back + MathUtils.euclideanModulo(flake.z - back + 0.35 * Math.cos(wind) * dt, WIDTH);
      flake.y -= flake.speed * dt;

      const cellX = Math.floor(flake.x / CELL_SIZE);
      const cellZ = Math.floor(flake.z / CELL_SIZE);
      const key = `${cellX},${cellZ}`;
      let surface = columns.get(key);
      if (surface === undefined) {
        if (columnBudget === 0) {
          position.setXYZ(i, flake.x, top + RADIUS, flake.z);
          continue;
        }
        columnBudget--;
        surface = bounds.min.y;
        // Check the middle and corners so flakes stay above a roof even at its edge.
        for (const [x, z] of COLUMN_PROBES) {
          ray.origin.x = (cellX + x) * CELL_SIZE;
          ray.origin.z = (cellZ + z) * CELL_SIZE;
          const hit = world.castRay(ray, rayLength, true, fixed);
          if (hit) surface = Math.max(surface, ray.origin.y - hit.timeOfImpact);
        }
        columns.set(key, surface);
      }

      const respawnHeight = Math.max(top, surface + 3);
      if (flake.y <= Math.max(bottom, surface + 0.08) || flake.y > respawnHeight + 4) {
        flake.y = respawnHeight + flake.seed * 3;
      }
      position.setXYZ(i, flake.x, flake.y, flake.z);
    }
    field.initialized = true;
    position.needsUpdate = true;
  });

  return (
    <points name="CampusSnow" geometry={field.geometry} frustumCulled={false}>
      <shaderMaterial uniforms={uniforms} vertexShader={VERTEX_SHADER} fragmentShader={FRAGMENT_SHADER}
        transparent depthWrite={false} toneMapped={false} />
    </points>
  );
}
