import { useEffect, useRef, type MutableRefObject } from "react";
import { useFrame } from "@react-three/fiber";
import { useAfterPhysicsStep, useRapier } from "@react-three/rapier";
import { Group, MathUtils, Mesh, type Object3D } from "three";
import { extractCampusLecturerModels, type CampusLecturerModel } from "./campusLecturerModels";
import { createCampusLecturerRoute, type CampusLecturerRoute } from "./campusLecturerRoutes";
import type { CampusNetwork } from "./campusMultiplayer";

interface WalkingLecturer {
  model: CampusLecturerModel;
  route: CampusLecturerRoute;
  timeOffset: number;
}

function animateLecturer({ model, route, timeOffset }: WalkingLecturer, seconds: number) {
  const phase = MathUtils.euclideanModulo(seconds + timeOffset, route.duration);
  const step = route.steps.find(({ endsAt }) => phase < endsAt) ?? route.steps[0];
  const { from, to, walkSeconds, turnSeconds, heading, turnAngle } = step;
  const time = phase - step.startsAt;
  const walkTime = Math.min(time, walkSeconds);
  const turn = turnSeconds > 0 ? MathUtils.smoothstep(time, walkSeconds, walkSeconds + turnSeconds) : 0;
  const stride = MathUtils.smoothstep(walkTime, 0, 0.2)
    * (1 - MathUtils.smoothstep(walkTime, walkSeconds - 0.2, walkSeconds));
  const swing = Math.sin(walkTime * 2 * Math.PI / 0.78) * stride;

  model.object.position.lerpVectors(from, to, walkTime / walkSeconds);
  model.object.position.y += Math.abs(swing) * 0.025;
  model.object.rotation.y = heading + turnAngle * turn;
  model.legs[0].rotation.z = swing * 0.32;
  model.legs[1].rotation.z = -swing * 0.32;
  model.arms[0].rotation.z = -swing * 0.20;
  model.arms[1].rotation.z = swing * 0.20;
}

export function CampusLecturers({ scene, network }: { scene: Object3D; network: MutableRefObject<CampusNetwork> }) {
  const root = useRef<Group>(null);
  const extracted = useRef<ReturnType<typeof extractCampusLecturerModels>>();
  const walking = useRef<WalkingLecturer[]>([]);
  const { world, rapier } = useRapier();

  useAfterPhysicsStep(() => {
    if (!root.current || extracted.current !== undefined) return;
    const result = extractCampusLecturerModels(scene);
    extracted.current = result;
    if (!result) return;

    walking.current = result.models.flatMap((model, index) => {
      const route = createCampusLecturerRoute(model.origin, world, rapier);
      return route ? [{ model, route, timeOffset: index * 1.27 }] : [];
    });
    for (const model of result.models) root.current.add(model.object);
    for (const mesh of result.sourceMeshes) mesh.visible = false;
  });

  useFrame(() => {
    const clock = network.current.serverClock;
    const seconds = (clock ? clock.time + (performance.now() - clock.receivedAt) : Date.now()) / 1000;
    walking.current.forEach((lecturer) => animateLecturer(lecturer, seconds));
  });

  useEffect(() => () => {
    const result = extracted.current;
    if (result) {
      for (const model of result.models) {
        model.object.removeFromParent();
        model.object.traverse((child) => { if (child instanceof Mesh) child.geometry.dispose(); });
      }
      for (const mesh of result.sourceMeshes) mesh.visible = true;
    }
    extracted.current = undefined;
    walking.current = [];
  }, [scene]);

  return <group ref={root} name="CampusLecturers" />;
}
