#include <jni.h>
#include <android/asset_manager_jni.h>
#include <whisper.h>
#include <string>
#include <vector>
#include <chrono>
#include <memory>

// All entry points are serialized by the Java owner. Weights remain strictly local.
static whisper_context* ctx=nullptr;
using Clock=std::chrono::steady_clock;
static bool expired(void* data) { return Clock::now() >= *static_cast<Clock::time_point*>(data); }

extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_qkdhdh11stack_m98smartai_OfflineVoice_setup(JNIEnv *env,jclass,jobject assets) {
    if(ctx)return JNI_TRUE;
    auto* manager=AAssetManager_fromJava(env,assets);
    if(!manager)return JNI_FALSE;
    std::unique_ptr<AAsset,decltype(&AAsset_close)> asset(
        AAssetManager_open(manager,"travel-base.bin",AASSET_MODE_BUFFER),&AAsset_close);
    if(!asset)return JNI_FALSE;
    auto* data=const_cast<void*>(AAsset_getBuffer(asset.get()));
    if(!data)return JNI_FALSE;
    auto opts=whisper_context_default_params();
    opts.use_gpu=false;opts.flash_attn=false;
    try {
        ctx=whisper_init_from_buffer_with_params(data,AAsset_getLength64(asset.get()),opts);
    }catch(...){ctx=nullptr;}
    return ctx?JNI_TRUE:JNI_FALSE;
}
extern "C" JNIEXPORT void JNICALL
Java_io_github_qkdhdh11stack_m98smartai_OfflineVoice_unload(JNIEnv*,jclass) {
    if(ctx)whisper_free(ctx);
    ctx=nullptr;
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_io_github_qkdhdh11stack_m98smartai_OfflineVoice_decode(JNIEnv *env,jclass,jfloatArray pcm,jstring lang) {
    if(!ctx||!pcm||!lang)return nullptr;
    int count=env->GetArrayLength(pcm);
    if(count<1600||count>16000*28)return nullptr;
    const char* code=env->GetStringUTFChars(lang,nullptr);
    if(!code)return nullptr;
    std::string language(code);env->ReleaseStringUTFChars(lang,code);
    // Only the short Korean question probe uses the smaller encoder. It
    // must never change the context used for subsequent language detection.
    const bool quick = language=="ko-short";
    if(quick){
        if(count>16000*6 || whisper_n_audio_ctx(ctx)<384)return nullptr;
        language="ko";
    }
    const bool automatic = language=="auto";
    if(!automatic && whisper_lang_id(language.c_str())<0)return nullptr;
    try {
        std::vector<float> samples(count);
        env->GetFloatArrayRegion(pcm,0,count,samples.data());
        if(env->ExceptionCheck())return nullptr;
        auto p=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        p.language=language.c_str();
        p.n_threads=4;
        p.no_context=true;p.translate=false;p.detect_language=false;
        p.no_timestamps=true;p.single_segment=true;
        p.print_progress=p.print_realtime=p.print_timestamps=p.print_special=false;
        p.suppress_nst=true;p.temperature=0;p.temperature_inc=0;p.greedy.best_of=1;
        p.max_tokens=180;
        auto until=Clock::now()+std::chrono::milliseconds(quick?2400:22000);
        p.abort_callback=&expired;p.abort_callback_user_data=&until;
        std::unique_ptr<whisper_state,decltype(&whisper_free_state)> probe(
            quick?whisper_init_state(ctx):nullptr,&whisper_free_state);
        if(quick){
            if(!probe || expired(&until))return nullptr;
            // 50 encoder positions/s. 384 covers the entire <=6 s input
            // including the padding added by TravelPolicy, with spare context.
            p.audio_ctx=384;
            if(whisper_full_with_state(ctx,probe.get(),p,samples.data(),count)!=0)return nullptr;
        }else if(whisper_full(ctx,p,samples.data(),count)!=0)return nullptr;
        if(expired(&until))return nullptr;
        std::string result;
        if(automatic){
            const int id=whisper_full_lang_id(ctx);
            if(id<0)return nullptr;
            const char* detected=whisper_lang_str(id);
            if(!detected)return nullptr;
            result=std::string(detected)+"\n";
        }
        int segments=quick ? whisper_full_n_segments_from_state(probe.get()) : whisper_full_n_segments(ctx);
        for(int i=0;i<segments;i++){
            if(quick){
                if(whisper_full_get_segment_no_speech_prob_from_state(probe.get(),i)>.60f)return nullptr;
                if(auto* value=whisper_full_get_segment_text_from_state(probe.get(),i))result+=value;
            }else{
                if(whisper_full_get_segment_no_speech_prob(ctx,i)>.88f)continue;
                if(auto* value=whisper_full_get_segment_text(ctx,i))result+=value;
            }
        }
        auto a=env->NewByteArray(static_cast<jsize>(result.size()));
        if(a && !result.empty())env->SetByteArrayRegion(a,0,result.size(),reinterpret_cast<const jbyte*>(result.data()));
        return a;
    }catch(...){return nullptr;}
}
