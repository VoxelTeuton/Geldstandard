use glam::{EulerRot, Mat4, Quat, Vec3, Vec4};
use std::collections::{BTreeMap, HashMap};

/// Layout shared with Szene.kt. IDs are integers, never rounded through floats.
#[repr(C)]
#[derive(bytemuck::Pod, bytemuck::Zeroable, Clone, Copy)]
pub struct Update {
    pub id: i32,
    pub parent: i32,
    pub asset: i32,
    pub shader: i32,
    pub position: [f32; 3],
    pub turret: f32,
    pub rotation: [f32; 4],
    pub scale: [f32; 3],
    pub time: f32,
    pub tint: [f32; 4],
    pub options: [f32; 4],
}

impl Update {
    fn local(&self) -> Mat4 {
        let [x, y, z, w] = self.rotation;
        let q = if w == 2. {
            Quat::from_euler(
                EulerRot::ZYX,
                z.to_radians(),
                y.to_radians(),
                x.to_radians(),
            )
        } else {
            Quat::from_array(self.rotation).normalize()
        };
        Mat4::from_scale_rotation_translation(self.scale.into(), q, self.position.into())
    }
}
pub struct Node {
    pub state: Update,
    local: Mat4,
    pub world: Mat4,
    pub visible: bool,
    attached_leaf: bool,
}

#[derive(Default)]
pub struct Scene {
    pub nodes: BTreeMap<i32, Node>,
    order: Vec<i32>,
}

impl Scene {
    pub fn apply(&mut self, updates: &[Update]) {
        if updates.is_empty() {
            return;
        }
        let mut reorder = false;
        let mut only_leaves = true;
        for u in updates {
            if u.shader < 0 {
                self.nodes.remove(&u.id);
                reorder = true;
                continue;
            }
            if let Some(old) = self.nodes.get_mut(&u.id) {
                reorder |= old.state.parent != u.parent;
                only_leaves &= old.attached_leaf;
                old.state = *u;
                old.local = u.local();
            } else {
                reorder = true;
                self.nodes.insert(
                    u.id,
                    Node {
                        state: *u,
                        local: u.local(),
                        world: Mat4::IDENTITY,
                        visible: false,
                        attached_leaf: false,
                    },
                );
            }
        }
        // A camera move also moves the sky and sun on the flat board.
        // Changes to leaves cannot affect any other world transform.
        if !reorder && only_leaves {
            for u in updates {
                Self::refresh(&mut self.nodes, u.id);
            }
            return;
        }
        if reorder {
            self.order.clear();
            let mut children = HashMap::<i32, Vec<i32>>::new();
            for (&id, n) in &self.nodes {
                children.entry(n.state.parent).or_default().push(id);
            }
            for n in self.nodes.values_mut() {
                n.visible = false;
                n.attached_leaf = false;
            }
            let mut stack = vec![0];
            while let Some(id) = stack.pop() {
                if id != 0 {
                    self.order.push(id);
                    self.nodes.get_mut(&id).unwrap().attached_leaf = !children.contains_key(&id);
                }
                if let Some(sub) = children.remove(&id) {
                    stack.extend(sub);
                }
            }
        }
        for &id in &self.order {
            Self::refresh(&mut self.nodes, id);
        }
    }

    fn refresh(nodes: &mut BTreeMap<i32, Node>, id: i32) {
        let parent = nodes[&id].state.parent;
        let (world, visible) = nodes
            .get(&parent)
            .map_or((Mat4::IDENTITY, true), |p| (p.world, p.visible));
        let n = nodes.get_mut(&id).unwrap();
        n.world = world * n.local;
        n.visible = visible && n.state.options[3] >= 0. && n.world.is_finite();
    }
}

pub fn camera(args: &[f32; 16]) -> [f32; 32] {
    let v = Mat4::look_at_rh(
        Vec3::from_slice(args),
        Vec3::from_slice(&args[3..]),
        Vec3::from_slice(&args[6..]),
    );
    let [a, b, c, d, near, far, ortho] = args[9..].try_into().unwrap();
    let proj = if ortho > 0. {
        Mat4::orthographic_rh_gl(a, b, c, d, near, far)
    } else {
        Mat4::perspective_rh_gl(2. * (12. / a).atan(), b, near, far)
    };
    let m = proj * v;
    let mut out = [0.; 32];
    out[..16].copy_from_slice(&m.to_cols_array());
    out[16..].copy_from_slice(&m.inverse().to_cols_array());
    out
}

pub struct Frustum([Vec4; 6]);
impl Frustum {
    pub fn new(m: Mat4) -> Self {
        let [x, y, z, w] = m.transpose().to_cols_array_2d().map(Vec4::from_array);
        Self([w + x, w - x, w + y, w - y, w + z, w - z].map(|p| p / p.truncate().length()))
    }
    pub fn visible(&self, center: Vec3, radius: f32) -> bool {
        self.0.iter().all(|p| p.dot(center.extend(1.)) >= -radius)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use bytemuck::Zeroable;
    #[test]
    fn projection_and_picking() {
        for ortho in [0., 1.] {
            let mut p = [
                0., 0., 8., 0., 0., 0., 0., 1., 0., 28., 1.5, -1., 1., 0.1, 100., ortho,
            ];
            if ortho > 0. {
                p[9] = -1.5;
            }
            let out = camera(&p);
            let m = Mat4::from_cols_slice(&out);
            let inv = Mat4::from_cols_slice(&out[16..]);
            let pt = Vec3::new(0.5, -0.75, 0.);
            assert!(inv.project_point3(m.project_point3(pt)).distance(pt) < 0.0001);
            let f = Frustum::new(m);
            assert!(f.visible(pt, 0.2));
            assert!(!f.visible(Vec3::new(0., 0., 10.), 0.1));
            assert!(!f.visible(Vec3::splat(1e4), 1.));
        }
    }
    #[test]
    fn graph_reparent_hide_remove() {
        let mut s = Scene::default();
        let mut a = Update {
            id: 3,
            position: [1., 0., 0.],
            scale: [2.; 3],
            rotation: [0., 0., 0., 2.],
            ..Update::zeroed()
        };
        let mut b = Update {
            id: 1,
            parent: 3,
            ..a
        };
        s.apply(&[b, a]);
        assert_eq!(s.nodes[&1].world.w_axis.x, 3.);
        assert!(s.nodes[&1].attached_leaf && !s.nodes[&3].attached_leaf);
        b.position[0] = 4.;
        s.apply(&[b]);
        assert_eq!(s.nodes[&1].world.w_axis.x, 9.);
        a.position[0] = 2.;
        s.apply(&[a]);
        assert_eq!(s.nodes[&1].world.w_axis.x, 10.);
        a.options[3] = -1.;
        s.apply(&[a]);
        assert!(!s.nodes[&1].visible);
        s.apply(&[b]);
        assert!(!s.nodes[&1].visible);
        a.shader = -1;
        s.apply(&[a]);
        s.apply(&[b]);
        assert!(!s.nodes[&1].visible && !s.nodes[&1].attached_leaf);
        b.parent = 0;
        s.apply(&[a, b]);
        assert!(s.nodes[&1].visible);
        assert_eq!(s.nodes.len(), 1);
    }
}
