mod gpu;
mod model;
mod particles;
mod scene;

use jni::{
    objects::{JByteArray, JByteBuffer, JFloatArray, JIntArray, JObject},
    JNIEnv,
};
use std::cell::RefCell;
use std::panic::{catch_unwind, AssertUnwindSafe};

thread_local! {
    // No raw native handles cross the JVM boundary. Each surface owns a render thread.
    static GPU: RefCell<Option<gpu::Renderer>> = const { RefCell::new(None) };
}

fn guarded<T: Default>(mut env: JNIEnv, body: impl FnOnce(&mut JNIEnv) -> Result<T, String>) -> T {
    let result = catch_unwind(AssertUnwindSafe(|| body(&mut env)))
        .unwrap_or_else(|_| Err("Rust renderer panic".into()));
    match result {
        Ok(v) => v,
        Err(e) => {
            let _ = env.throw_new("java/lang/IllegalStateException", e);
            T::default()
        }
    }
}
fn floats<const N: usize>(env: &JNIEnv, array: &JFloatArray) -> Result<[f32; N], String> {
    let mut args = [0.; N];
    env.get_float_array_region(array, 0, &mut args)
        .map_err(|e| e.to_string())?;
    if !args.iter().all(|v| v.is_finite()) {
        return Err("non-finite frame input".into());
    }
    Ok(args)
}

#[no_mangle]
extern "system" fn Java_de_teutonstudio_zentralbank_grafik_Rust3D_camera(
    env: JNIEnv,
    _: JObject,
    input: JFloatArray,
    out: JFloatArray,
) {
    guarded(env, |env| {
        let result = scene::camera(&floats(env, &input)?);
        env.set_float_array_region(&out, 0, &result)
            .map_err(|e| e.to_string())
    })
}

#[no_mangle]
extern "system" fn Java_de_teutonstudio_zentralbank_grafik_Rust3D_open(env: JNIEnv, _: JObject) {
    guarded(env, |_| {
        GPU.with(|cell| {
            *cell.borrow_mut() = Some(unsafe { gpu::Renderer::new()? });
            Ok(())
        })
    })
}
#[no_mangle]
extern "system" fn Java_de_teutonstudio_zentralbank_grafik_Rust3D_close(env: JNIEnv, _: JObject) {
    guarded(env, |_| {
        GPU.with(|cell| {
            cell.borrow_mut().take();
            Ok(())
        })
    })
}

fn renderer<T>(body: impl FnOnce(&mut gpu::Renderer) -> Result<T, String>) -> Result<T, String> {
    GPU.with(|cell| body(cell.borrow_mut().as_mut().ok_or("no current renderer")?))
}

#[no_mangle]
extern "system" fn Java_de_teutonstudio_zentralbank_grafik_Rust3D_upload(
    env: JNIEnv,
    _: JObject,
    id: i32,
    kind: i32,
    a: i32,
    b: i32,
    data: JByteArray,
    indices: JIntArray,
) {
    guarded(env, |env| {
        let bytes = env.convert_byte_array(data).map_err(|e| e.to_string())?;
        let mut ii = vec![0; env.get_array_length(&indices).map_err(|e| e.to_string())? as usize];
        if !ii.is_empty() {
            env.get_int_array_region(&indices, 0, bytemuck::cast_slice_mut(&mut ii))
                .map_err(|e| e.to_string())?;
        }
        renderer(|r| unsafe { r.upload(id, kind, a, b, &bytes, ii) })
    })
}

#[no_mangle]
extern "system" fn Java_de_teutonstudio_zentralbank_grafik_Rust3D_frame(
    env: JNIEnv,
    _: JObject,
    input: JFloatArray,
    buffer: JByteBuffer,
    count: i32,
) -> i32 {
    guarded(env, |env| {
        let args = floats(env, &input)?;
        let ptr = env
            .get_direct_buffer_address(&buffer)
            .map_err(|e| e.to_string())?;
        let capacity = env
            .get_direct_buffer_capacity(&buffer)
            .map_err(|e| e.to_string())?;
        if count < 0
            || count as usize > capacity / std::mem::size_of::<scene::Update>()
            || !ptr.cast::<scene::Update>().is_aligned()
        {
            return Err("invalid command buffer".into());
        }
        // Direct buffer remains strongly referenced during this call. Android only
        // returns it to the UI writer once eglSwapBuffers has completed.
        let commands =
            unsafe { std::slice::from_raw_parts(ptr.cast::<scene::Update>(), count as usize) };
        renderer(|r| unsafe { r.render(args, commands).map(|d| d as i32) })
    })
}
