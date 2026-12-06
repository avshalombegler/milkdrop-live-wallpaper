// Thin JNI bridge to libprojectM 4.x. Every call must be made on the thread
// that owns the current OpenGL ES 3 context (the wallpaper's GL thread).

#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <string>

#include <projectM-4/projectM.h>
#include <projectM-4/playlist.h>

#define TAG "projectm-jni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

namespace {

struct Instance {
    projectm_handle pm = nullptr;
    projectm_playlist_handle playlist = nullptr;
    uint32_t presetCount = 0;
};

Instance* from(jlong ptr) { return reinterpret_cast<Instance*>(ptr); }

std::string toString(JNIEnv* env, jstring s) {
    if (s == nullptr) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    std::string out(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(s, chars);
    return out;
}

}  // namespace

extern "C" {

// Replaces the playlist content with the given play order (built in Kotlin, category-balanced,
// may repeat files) and starts at its beginning.
static uint32_t loadPresets(JNIEnv* env, Instance* inst, jobjectArray files, bool hardCut) {
    if (inst->playlist == nullptr) return 0;
    projectm_playlist_clear(inst->playlist);
    jsize n = files == nullptr ? 0 : env->GetArrayLength(files);
    uint32_t added = 0;
    for (jsize i = 0; i < n; i++) {
        auto js = static_cast<jstring>(env->GetObjectArrayElement(files, i));
        std::string path = toString(env, js);
        env->DeleteLocalRef(js);
        if (projectm_playlist_add_preset(inst->playlist, path.c_str(), true)) added++;
    }
    inst->presetCount = projectm_playlist_size(inst->playlist);
    if (inst->presetCount > 0) projectm_playlist_set_position(inst->playlist, 0, hardCut);
    return inst->presetCount;
}

JNIEXPORT jlong JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_create(
        JNIEnv* env, jclass, jobjectArray presetFiles, jstring textureDir,
        jint width, jint height, jdouble presetSeconds, jdouble softCutSeconds) {
    projectm_handle pm = projectm_create();
    if (pm == nullptr) {
        LOGW("projectm_create() failed (OpenGL ES 3 context missing?)");
        return 0;
    }

    std::string textures = toString(env, textureDir);
    const char* paths[] = {textures.c_str()};
    projectm_set_texture_search_paths(pm, paths, 1);

    projectm_set_fps(pm, 30);
    projectm_set_preset_duration(pm, presetSeconds);
    projectm_set_soft_cut_duration(pm, softCutSeconds);
    projectm_set_hard_cut_enabled(pm, false);
    projectm_set_aspect_correction(pm, true);
    projectm_set_window_size(pm, static_cast<size_t>(width), static_cast<size_t>(height));

    auto* inst = new Instance();
    inst->pm = pm;
    inst->playlist = projectm_playlist_create(pm);
    if (inst->playlist != nullptr) {
        // The order is already randomized per category; play it as given.
        projectm_playlist_set_shuffle(inst->playlist, false);
        projectm_playlist_set_retry_count(inst->playlist, 10);
        loadPresets(env, inst, presetFiles, true);
    }
    LOGI("projectM created %dx%d, %u presets", width, height, inst->presetCount);
    return reinterpret_cast<jlong>(inst);
}

JNIEXPORT jint JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_setPresets(
        JNIEnv* env, jclass, jlong ptr, jobjectArray presetFiles, jboolean hardCut) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return 0;
    return static_cast<jint>(loadPresets(env, inst, presetFiles, hardCut == JNI_TRUE));
}

// Removes the current preset from the playlist and switches to another one.
JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_removeCurrent(JNIEnv*, jclass, jlong ptr, jboolean hardCut) {
    Instance* inst = from(ptr);
    if (inst == nullptr || inst->playlist == nullptr || inst->presetCount == 0) return;
    uint32_t pos = projectm_playlist_get_position(inst->playlist);
    projectm_playlist_remove_preset(inst->playlist, pos);
    inst->presetCount = projectm_playlist_size(inst->playlist);
    if (inst->presetCount > 0) projectm_playlist_play_next(inst->playlist, hardCut == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_setPresetDuration(JNIEnv*, jclass, jlong ptr, jdouble seconds) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_preset_duration(inst->pm, seconds);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_setFps(JNIEnv*, jclass, jlong ptr, jint fps) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_fps(inst->pm, fps);
}

// Per-vertex (warp) mesh resolution; projectM clamps to [8,300] and rounds up to even.
JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_setMeshSize(JNIEnv*, jclass, jlong ptr, jint w, jint h) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_mesh_size(inst->pm, static_cast<size_t>(w), static_cast<size_t>(h));
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_setBeatSensitivity(JNIEnv*, jclass, jlong ptr, jfloat value) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_beat_sensitivity(inst->pm, value);
}

// Beat-based hard cuts: switch immediately on a sudden loudness jump ("drop"),
// but not earlier than minSeconds after the previous switch.
JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_setHardCut(
        JNIEnv*, jclass, jlong ptr, jboolean enabled, jdouble minSeconds, jfloat sensitivity) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_hard_cut_enabled(inst->pm, enabled == JNI_TRUE);
    projectm_set_hard_cut_duration(inst->pm, minSeconds);
    projectm_set_hard_cut_sensitivity(inst->pm, sensitivity);
}

// Lock: no automatic switches (timer, drop); explicit switches below still work.
JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_setPresetLocked(JNIEnv*, jclass, jlong ptr, jboolean locked) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_preset_locked(inst->pm, locked == JNI_TRUE);
}

// Back through the history of shown presets (up to 1000).
JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_previousPreset(JNIEnv*, jclass, jlong ptr, jboolean hardCut) {
    Instance* inst = from(ptr);
    if (inst == nullptr || inst->playlist == nullptr || inst->presetCount == 0) return;
    projectm_playlist_play_last(inst->playlist, hardCut == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_destroy(JNIEnv*, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    if (inst->playlist != nullptr) projectm_playlist_destroy(inst->playlist);
    if (inst->pm != nullptr) projectm_destroy(inst->pm);
    delete inst;
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_resize(JNIEnv*, jclass, jlong ptr, jint width, jint height) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_window_size(inst->pm, static_cast<size_t>(width), static_cast<size_t>(height));
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_addPcmU8Mono(
        JNIEnv* env, jclass, jlong ptr, jbyteArray samples, jint count) {
    Instance* inst = from(ptr);
    if (inst == nullptr || samples == nullptr || count <= 0) return;
    jbyte* data = env->GetByteArrayElements(samples, nullptr);
    if (data == nullptr) return;
    projectm_pcm_add_uint8(inst->pm, reinterpret_cast<const uint8_t*>(data),
                           static_cast<unsigned int>(count), PROJECTM_MONO);
    env->ReleaseByteArrayElements(samples, data, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_renderFrame(JNIEnv*, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_opengl_render_frame(inst->pm);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_nextPreset(JNIEnv*, jclass, jlong ptr, jboolean hardCut) {
    Instance* inst = from(ptr);
    if (inst == nullptr || inst->playlist == nullptr || inst->presetCount == 0) return;
    projectm_playlist_play_next(inst->playlist, hardCut == JNI_TRUE);
}

// Current playlist index (cheap; polled every frame to notice preset switches).
JNIEXPORT jint JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_playlistPosition(JNIEnv*, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    if (inst == nullptr || inst->playlist == nullptr || inst->presetCount == 0) return -1;
    return static_cast<jint>(projectm_playlist_get_position(inst->playlist));
}

JNIEXPORT jint JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_presetCount(JNIEnv*, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    return inst == nullptr ? 0 : static_cast<jint>(inst->presetCount);
}

JNIEXPORT jstring JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_currentPreset(JNIEnv* env, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    if (inst == nullptr || inst->playlist == nullptr || inst->presetCount == 0) return env->NewStringUTF("");
    uint32_t pos = projectm_playlist_get_position(inst->playlist);
    char* item = projectm_playlist_item(inst->playlist, pos);
    if (item == nullptr) return env->NewStringUTF("");
    jstring result = env->NewStringUTF(item);
    projectm_playlist_free_string(item);
    return result;
}

}  // extern "C"
