#include <jni.h>
#include <string>
#include "RoomForgeCore.hpp"

extern "C" {
void RF_BuildDefaultRoom(float width, float depth, float height, float bevel);
int32_t RF_GetRoomVertexCount();
int32_t RF_Unity_GetDetectedItemCount();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_roomforge_app_NativeBridge_buildRoomAndGetVertexCount(
        JNIEnv* /*env*/,
        jobject /*thiz*/,
        jfloat width,
        jfloat depth,
        jfloat height,
        jfloat bevel) {
    RF_BuildDefaultRoom(width, depth, height, bevel);
    return RF_GetRoomVertexCount();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_roomforge_app_NativeBridge_getUnityDetectedItemCount(
        JNIEnv* /*env*/,
        jobject /*thiz*/) {
    return RF_Unity_GetDetectedItemCount();
}
