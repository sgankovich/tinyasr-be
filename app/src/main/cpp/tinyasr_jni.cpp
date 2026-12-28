#include <jni.h>

#include <cstring>
#include <string>

#include "tinyasr_dictation.h"

namespace {

class UtfChars {
public:
    UtfChars(JNIEnv *env, jstring value) : env_(env), value_(value) {
        if (value_ != nullptr) {
            chars_ = env_->GetStringUTFChars(value_, nullptr);
        }
    }

    ~UtfChars() {
        if (chars_ != nullptr) {
            env_->ReleaseStringUTFChars(value_, chars_);
        }
    }

    UtfChars(const UtfChars &) = delete;
    UtfChars &operator=(const UtfChars &) = delete;

    const char *get() const { return chars_; }

private:
    JNIEnv *env_;
    jstring value_;
    const char *chars_ = nullptr;
};

void throw_io(JNIEnv *env, const std::string &message) {
    jclass error_class = env->FindClass("java/io/IOException");
    if (error_class != nullptr) {
        env->ThrowNew(error_class, message.c_str());
    }
}

}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_by_tinyasr_dictation_TinyAsrEngine_nativeTranscribe(
    JNIEnv *env, jclass, jstring model_path, jstring vad_path, jstring pcm_path,
    jstring language) {
    UtfChars model(env, model_path);
    UtfChars vad(env, vad_path);
    UtfChars pcm(env, pcm_path);
    UtfChars lang(env, language);

    if (model.get() == nullptr || vad.get() == nullptr || pcm.get() == nullptr ||
        lang.get() == nullptr) {
        throw_io(env, "Could not read JNI arguments");
        return nullptr;
    }

    char error[512] = {0};
    char *text = tinyasr_dictation_transcribe(
        model.get(), vad.get(), pcm.get(), lang.get(), error, sizeof(error));

    if (text == nullptr) {
        throw_io(env, error[0] == 0 ? "TinyASR transcription failed" : error);
        return nullptr;
    }

    const size_t length = std::strlen(text);
    jbyteArray result = env->NewByteArray(static_cast<jsize>(length));
    if (result != nullptr && length > 0) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(length),
                                reinterpret_cast<const jbyte *>(text));
    }
    tinyasr_dictation_string_free(text);
    return result;
}
