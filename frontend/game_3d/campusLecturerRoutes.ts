import { MathUtils, Vector3 } from "three";
import type * as Rapier from "@dimforge/rapier3d-compat";

const WALK_SPEED = 0.85;
const TURN_SPEED = Math.PI / 0.55;
const FLOOR_SAMPLE_SPACING = 0.12;
const DOWN = { x: 0, y: -1, z: 0 };
const UPRIGHT = { x: 0, y: 0, z: 0, w: 1 };

interface ClassroomLayout {
  points: [x: number, z: number][];
  narrow?: boolean;
}

// Distances are in meters from the lecturer's original spot by the teaching wall.
const CLASSROOM_LAYOUTS: ClassroomLayout[] = [
  { points: [[0, 0], [0, 0.75], [7.25, 0.75], [7.25, 3.25], [0, 3.25]] }, // Ground floor
  { points: [[0, 0], [2.4, 0.2], [7.5, 0.2], [7.5, 2.4], [1.5, 2.4]] }, // Upper floor, long classrooms
  { points: [[0, 0], [1.9, 0.2], [5.3, 0.2], [5.3, 2.4], [1.1, 2.4]] }, // Upper floor, short classrooms
  { points: [[0, 0], [1.3, 1], [5.3, 1], [1.3, 1]], narrow: true }, // R204 has one aisle to the back
];

interface RouteStep {
  from: Vector3;
  to: Vector3;
  startsAt: number;
  endsAt: number;
  walkSeconds: number;
  turnSeconds: number;
  heading: number;
  turnAngle: number;
}

export interface CampusLecturerRoute {
  steps: RouteStep[];
  duration: number;
}

export function createCampusLecturerRoute(
  origin: Vector3, world: Rapier.World, rapier: Pick<typeof Rapier, "Capsule" | "Ray" | "QueryFilterFlags">,
): CampusLecturerRoute | null {
  const fixed = rapier.QueryFilterFlags.ONLY_FIXED;
  const body = [{ height: 0.95, shape: new rapier.Capsule(0.57, 0.35) }];
  const narrowBody = [
    { height: 0.53, shape: new rapier.Capsule(0.20, 0.30) },
    { height: 1.40, shape: new rapier.Capsule(0.16, 0.35) },
  ];

  function floorAt(x: number, z: number) {
    const y = origin.y + 0.2;
    const hit = world.castRayAndGetNormal(new rapier.Ray({ x, y, z }, DOWN), 0.35, true, fixed);
    if (!hit || hit.normal.y < 0.8) return null;
    const floor = y - hit.timeOfImpact;
    return Math.abs(floor - origin.y) <= 0.04 ? floor : null;
  }

  for (const layout of CLASSROOM_LAYOUTS) {
    const shapes = layout.narrow ? narrowBody : body;
    const points = layout.points.map(([x, z]) => new Vector3(origin.x + x, origin.y, origin.z + z));
    const segments = points.map((from, index) => {
      const to = points[(index + 1) % points.length];
      const direction = to.clone().sub(from);
      const length = direction.length();
      const heading = Math.atan2(-direction.z, direction.x); // The unrotated model faces +X.
      direction.divideScalar(length);
      return { from, to, direction, length, heading };
    });

    const clear = segments.every(({ from, to, direction, length }) => {
      const floor = floorAt(from.x, from.z);
      if (floor === null || shapes.some(({ height, shape }) => world.castShape(
        { x: from.x, y: floor + height, z: from.z }, UPRIGHT, direction, shape, 0, length, true, fixed,
      ) !== null)) return false;

      const count = Math.ceil(length / FLOOR_SAMPLE_SPACING);
      for (let i = 1; i <= count; i++) {
        const x = MathUtils.lerp(from.x, to.x, i / count);
        const z = MathUtils.lerp(from.z, to.z, i / count);
        if (floorAt(x, z) === null) return false;
      }
      return true;
    });
    if (!clear) continue;

    let duration = 0;
    const steps = segments.map(({ from, to, length, heading }, index) => {
      const nextHeading = segments[(index + 1) % segments.length].heading;
      const turnAngle = MathUtils.euclideanModulo(nextHeading - heading + Math.PI, Math.PI * 2) - Math.PI;
      const walkSeconds = length / WALK_SPEED;
      const turnSeconds = Math.abs(turnAngle) / TURN_SPEED;
      const startsAt = duration;
      duration += walkSeconds + turnSeconds + (Math.abs(turnAngle) > 0.9 * Math.PI ? 0.3 : 0);
      return { from, to, startsAt, endsAt: duration, walkSeconds, turnSeconds, heading, turnAngle };
    });
    return { steps, duration };
  }
  return null;
}
