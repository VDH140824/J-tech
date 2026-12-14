import { Box3, BufferGeometry, Group, Mesh, Sphere, Vector3, type Object3D } from "three";

const LECTURER_MESH = /^ALPHA_OCCUPANTS_Female[_ ]teacher[_ ](.+)$/;
const SECTIONS = ["body", "leftLeg", "rightLeg", "leftArm", "rightArm"] as const;
type Section = typeof SECTIONS[number];

interface SourcePart {
  mesh: Mesh;
  name: string;
}

interface MeshSlice {
  part: SourcePart;
  indices: number[];
  bounds: Box3;
}

export interface CampusLecturerModel {
  object: Group;
  origin: Vector3;
  legs: [Group, Group];
  arms: [Group, Group];
}

function torsoCenters(torso: Mesh) {
  const positions = torso.geometry.getAttribute("position");
  const point = new Vector3();
  const torsos: Box3[] = [];
  // The map combines the torsos from separate classrooms into one mesh.
  for (let i = 0; i < positions.count; i++) {
    point.fromBufferAttribute(positions, i).applyMatrix4(torso.matrixWorld);
    const bounds = torsos.find((room) => room.distanceToPoint(point) < 0.8);
    if (bounds) bounds.expandByPoint(point);
    else torsos.push(new Box3(point.clone(), point.clone()));
  }
  return torsos.map((bounds) => bounds.getCenter(new Vector3()));
}

function sectionBounds(slices: MeshSlice[]) {
  const bounds = new Box3();
  for (const slice of slices) bounds.union(slice.bounds.clone().applyMatrix4(slice.part.mesh.matrixWorld));
  return bounds;
}

function addMeshes(
  group: Group, slices: MeshSlice[], pivot: Vector3, attributeCopies: Map<Mesh, BufferGeometry["attributes"]>,
) {
  for (const slice of slices) {
    const { mesh: source, name } = slice.part;
    let attributes = attributeCopies.get(source);
    if (!attributes) {
      // Share the vertex buffers across the extracted pieces of each source mesh.
      attributes = source.geometry.clone().attributes;
      attributeCopies.set(source, attributes);
    }
    const geometry = new BufferGeometry();
    for (const [key, attribute] of Object.entries(attributes)) geometry.setAttribute(key, attribute);
    geometry.setIndex(slice.indices);
    geometry.boundingBox = slice.bounds;
    geometry.boundingSphere = slice.bounds.getBoundingSphere(new Sphere());
    const mesh = new Mesh(geometry, source.material);
    mesh.name = name;
    mesh.castShadow = source.castShadow;
    mesh.receiveShadow = source.receiveShadow;
    mesh.applyMatrix4(source.matrixWorld);
    mesh.position.sub(pivot);
    group.add(mesh);
  }
}

export function extractCampusLecturerModels(scene: Object3D) {
  const parts: SourcePart[] = [];
  scene.updateWorldMatrix(true, true);
  scene.traverseVisible((object) => {
    const match = object.name.match(LECTURER_MESH);
    if (match && object instanceof Mesh) parts.push({ mesh: object, name: match[1] });
  });
  const torso = parts.find((part) => part.name === "torso")?.mesh;
  if (!torso?.geometry.getAttribute("position")) return null;

  const lecturers = torsoCenters(torso).map((center) => ({
    center, sections: { body: [], leftLeg: [], rightLeg: [], leftArm: [], rightArm: [] } as Record<Section, MeshSlice[]>,
  }));
  if (!lecturers.length) return null;

  const centroid = new Vector3();
  for (const part of parts) {
    const { mesh, name } = part;
    const positions = mesh.geometry.getAttribute("position");
    const indices = mesh.geometry.getIndex();
    const count = indices?.count ?? positions?.count ?? 0;
    if (!positions || !count || count % 3 !== 0 || Array.isArray(mesh.material)) return null;

    const localPoints = Array.from({ length: positions.count }, (_, i) => new Vector3().fromBufferAttribute(positions, i));
    const slices = new Map<MeshSlice[], MeshSlice>();
    const isLeg = /^(legs|shoes)/.test(name);
    const isArm = /^(sleeves|forearms|hands)/.test(name);
    for (let i = 0; i < count; i += 3) {
      const a = indices?.getX(i) ?? i;
      const b = indices?.getX(i + 1) ?? i + 1;
      const c = indices?.getX(i + 2) ?? i + 2;
      centroid.copy(localPoints[a]).add(localPoints[b]).add(localPoints[c]).multiplyScalar(1 / 3).applyMatrix4(mesh.matrixWorld);
      const lecturer = lecturers.find(({ center }) => Math.abs(center.y - centroid.y) < 1.35
        && Math.hypot(center.x - centroid.x, center.z - centroid.z) < 0.8);
      if (!lecturer) return null;

      // The baked models face +X, so the center of the torso separates the limbs on Z.
      const side = centroid.z < lecturer.center.z ? "left" : "right";
      const section: Section = isLeg ? `${side}Leg` : isArm ? `${side}Arm` : "body";
      const target = lecturer.sections[section];
      let slice = slices.get(target);
      if (!slice) {
        slice = { part, indices: [], bounds: new Box3() };
        slices.set(target, slice);
        target.push(slice);
      }
      slice.indices.push(a, b, c);
      slice.bounds.expandByPoint(localPoints[a]).expandByPoint(localPoints[b]).expandByPoint(localPoints[c]);
    }
  }
  if (lecturers.some(({ sections }) => SECTIONS.some((section) => !sections[section].length))) return null;

  const attributeCopies = new Map<Mesh, BufferGeometry["attributes"]>();
  const models = lecturers.map(({ center, sections }, i): CampusLecturerModel => {
    const leftLeg = sectionBounds(sections.leftLeg);
    const rightLeg = sectionBounds(sections.rightLeg);
    const origin = new Vector3(center.x, Math.min(leftLeg.min.y, rightLeg.min.y), center.z);
    const object = new Group();
    object.name = `CampusLecturer-${i + 1}`;
    object.position.copy(origin);
    addMeshes(object, sections.body, origin, attributeCopies);

    const limb = (section: Exclude<Section, "body">, bounds: Box3) => {
      const group = new Group();
      const pivot = new Vector3(center.x, bounds.max.y - 0.04, (bounds.min.z + bounds.max.z) / 2);
      group.position.copy(pivot).sub(origin);
      addMeshes(group, sections[section], pivot, attributeCopies);
      object.add(group);
      return group;
    };
    return {
      object, origin,
      legs: [limb("leftLeg", leftLeg), limb("rightLeg", rightLeg)],
      arms: [limb("leftArm", sectionBounds(sections.leftArm)), limb("rightArm", sectionBounds(sections.rightArm))],
    };
  });
  return { sourceMeshes: parts.map((part) => part.mesh), models };
}
