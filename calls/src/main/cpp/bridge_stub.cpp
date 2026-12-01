// PaperChat: replacement for Telegram X's bridge.cpp (only onFatalError is needed by tgvoip.cpp).
#include <jni.h>
#include <string>
#include <android/log.h>
#include "bridge.h"

void onFatalError (JNIEnv *env, const std::string &message, int cause) {
  __android_log_print(ANDROID_LOG_ERROR, "PaperChatCalls", "fatal (%d): %s", cause, message.c_str());
  jclass ex = env->FindClass("java/lang/IllegalStateException");
  if (ex != nullptr) env->ThrowNew(ex, message.c_str());
}
