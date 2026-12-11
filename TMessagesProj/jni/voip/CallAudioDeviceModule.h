#ifndef TELEGRAM_VOIP_CALL_AUDIO_DEVICE_MODULE_H
#define TELEGRAM_VOIP_CALL_AUDIO_DEVICE_MODULE_H

#include <jni.h>

#include <functional>

#include "api/scoped_refptr.h"
#include "api/audio/audio_device.h"

namespace webrtc {
class TaskQueueFactory;
}

namespace tgvoip {


enum class CallAudioDeviceMode : int {

    Java = 1,

    OpenSLES = 2,
};

using AudioDeviceModuleFactory = std::function<webrtc::scoped_refptr<webrtc::AudioDeviceModule>(webrtc::TaskQueueFactory *)>;


void InitCallAudioDevice(JNIEnv *env);


AudioDeviceModuleFactory CreateCallAudioDeviceModuleFactory(int mode);

}

#endif
