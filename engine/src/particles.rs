//! The scene owns one emitter per fire or gun. Only visible particles reach
//! the shared sphere batch. Sampling is independent of the display frequency.
use glam::{Mat4, Quat, Vec3};
use std::f32::consts::PI;

pub const FIRE: i32 = 12;
pub const SIEGE: i32 = 13;
pub struct Particle {
    pub transform: Mat4,
    pub color: [f32; 4],
}
fn particle(p: Vec3, scale: Vec3, rotation: Quat, rgb: u32, alpha: f32) -> Particle {
    Particle {
        transform: Mat4::from_scale_rotation_translation(scale, rotation, p),
        color: [
            (rgb >> 16) as f32 / 255.,
            ((rgb >> 8) & 255) as f32 / 255.,
            (rgb & 255) as f32 / 255.,
            alpha,
        ],
    }
}
pub fn fire(time: f32, offset: f32, mut emit: impl FnMut(Particle)) {
    let t = time % 120.;
    for i in 0..5 {
        let j = i as f32;
        let phase = t * 6. + j * 3.7 + offset;
        let (z, x) = (j * 2.4).sin_cos();
        let base = Vec3::new(x * 0.32, 0., z * 0.32);
        let h = 0.78 + 0.16 * phase.sin() + 0.1 * (phase * 2.7).cos();
        let wind = 0.08 + 0.065 * (phase * 1.4).sin();
        emit(particle(
            base + Vec3::Y * h * 0.42,
            Vec3::new(0.205, h * 0.48, 0.205),
            Quat::IDENTITY,
            0xf2390a,
            1.,
        ));
        emit(particle(
            base + Vec3::new(wind, h * 0.69, 0.03),
            Vec3::new(0.164, h * 0.52, 0.162),
            Quat::from_rotation_z((-wind * 80.).to_radians()),
            0xff8416,
            1.,
        ));
        emit(particle(
            base + Vec3::new(wind * 0.65, h * 0.37, 0.106),
            Vec3::new(0.15, h * 0.38, 0.154),
            Quat::IDENTITY,
            0xffe469,
            1.,
        ));
        let age = (t * 0.72 + j * 0.2 + offset * 0.37).fract();
        let radius = (0.12 + 0.21 * age) * ((1. - age) * 4.).min(1.);
        emit(particle(
            Vec3::new(
                0.14 + 0.53 * age + 0.1 * (4. * t + j).sin(),
                0.86 + age * 1.54,
                0.09 * (j * 1.5).cos(),
            ),
            Vec3::splat(radius),
            Quat::IDENTITY,
            0x544d49,
            0.67,
        ));
        let spark = (t * 1.5 + 0.2 * j).fract();
        emit(particle(
            Vec3::new(
                0.38 * (2. * j).cos() + 0.28 * spark,
                0.64 + 1.02 * spark,
                0.37 * (2. * j).sin(),
            ),
            Vec3::new(0.026, 0.05, 0.028) * (1. - spark),
            Quat::IDENTITY,
            0xffe469,
            1.,
        ));
    }
}

pub fn siege(time: f32, offset: f32, range: f32, mut emit: impl FnMut(Particle)) {
    let t = (time + offset * 3.2) % 3.2;
    let flight = 0.09 + range * 0.22;
    let impact = Vec3::X * range;
    let mut add = |p: Vec3, r: f32, x: f32, color: u32, alpha: f32| {
        if r > 0.0001 {
            emit(particle(
                p,
                Vec3::new(r * x, r, r),
                Quat::IDENTITY,
                color,
                alpha,
            ));
        }
    };
    add(Vec3::ZERO, 0.085 * (1. - t / 0.13), 1.65, 0xffb528, 1.);
    if t < flight {
        add(impact * (t / flight), 0.036, 2.2, 0xfff5c4, 1.);
    }
    let age = |duration: f32, delay: f32| ((t - flight - delay) / duration).clamp(0., 1.);
    let hit = age(0.23, 0.);
    add(
        impact + Vec3::Y * 0.09 * hit,
        0.15 * (hit * PI).sin(),
        1.,
        0xff721f,
        1.,
    );
    let f = age(0.37, 0.);
    let y = 0.95 * f - 1.18 * f * f;
    let r = 0.034 * (f * PI).sin();
    add(impact + Vec3::new(0., y, 0.26 * f), r, 1., 0xffee96, 1.);
    add(
        impact + Vec3::new(0., y + 0.06 * f, -0.1924 * f),
        r,
        1.,
        0xffcb60,
        1.,
    );
    let smoke = age(0.76, 0.06);
    add(
        impact + Vec3::new(0.1, 0.38, -0.06) * smoke,
        0.125 * (smoke * PI).sin(),
        1.18,
        0x929392,
        0.57,
    );
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn salvo_has_flight_hit_and_quiet_period() {
        let positions = |t| {
            let mut out = vec![];
            siege(t, 0., 1., |p| out.push(p.transform.w_axis.x));
            out
        };
        assert_eq!(positions(0.), [0., 0.]);
        assert!((positions(0.155)[0] - 0.5).abs() < 0.001);
        assert!(positions(0.4).len() >= 3);
        assert!(positions(2.).is_empty());
    }
}
