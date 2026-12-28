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
    const bool review = language=="review-ko";
    if(review)language="ko";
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
        p.max_tokens=review?64:180;
        auto until=Clock::now()+std::chrono::milliseconds(review?4200:22000);
        p.abort_callback=&expired;p.abort_callback_user_data=&until;
        const int status=whisper_full(ctx,p,samples.data(),count);
        if(expired(&until)){
            if(!review)return nullptr;
            const std::string reason="timeout\n-";
            auto a=env->NewByteArray(static_cast<jsize>(reason.size()));
            if(a)env->SetByteArrayRegion(a,0,reason.size(),reinterpret_cast<const jbyte*>(reason.data()));
            return a;
        }
        if(status!=0)return nullptr;
        std::string result;
        if(automatic){
            const int id=whisper_full_lang_id(ctx);
            if(id<0)return nullptr;
            const char* detected=whisper_lang_str(id);
            if(!detected)return nullptr;
            result=std::string(detected)+"\n";
        }
        if(review){
            // Only use plain text tokens for the leading confidence screen.
            // The caller separately requires agreement on a long Korean suffix.
            if(whisper_full_n_segments(ctx)!=1 ||
                whisper_full_get_segment_no_speech_prob(ctx,0)>.55f)
                return env->NewByteArray(0);
            float sum=0,lowest=1;
            int taken=0;
            for(int i=0;i<whisper_full_n_tokens(ctx,0)&&taken<6;i++){
                if(whisper_full_get_token_id(ctx,0,i)>=whisper_token_eot(ctx))continue;
                const float pToken=whisper_full_get_token_p(ctx,0,i);
                sum+=pToken;
                if(pToken<lowest)lowest=pToken;
                taken++;
            }
            if(taken<2||!(sum>=.49f*taken))return env->NewByteArray(0);
            if(taken>=5&&lowest>=.42f&&sum>=.86f*taken)result="high\n";
            else result=(taken>=3&&lowest>=.18f&&sum>=.73f*taken)?"strong\n":"fair\n";
        }
        for(int i=0;i<whisper_full_n_segments(ctx);i++){
            if(whisper_full_get_segment_no_speech_prob(ctx,i)>.88f)continue;
            if(auto* value=whisper_full_get_segment_text(ctx,i))result+=value;
        }
        auto a=env->NewByteArray(static_cast<jsize>(result.size()));
        if(a && !result.empty())env->SetByteArrayRegion(a,0,result.size(),reinterpret_cast<const jbyte*>(result.data()));
        return a;
    }catch(...){return nullptr;}
}
