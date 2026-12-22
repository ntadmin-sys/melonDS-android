#include <jni.h>
#include <cstdio>
#include <string>
#include <vector>
#include "MPInterface.h"
#include "net/LAN.h"

using namespace melonDS;

namespace {

// Discovery is owned by this JNI bridge. Keeping track of the interface prevents
// a late stop call from replacing the interface used by a running emulator.
LAN* discoveryLan = nullptr;
bool discoveryOwnsInterface = false;

LAN* getLanInterface()
{
    if (MPInterface::GetType() != MPInterface_LAN)
        return nullptr;

    return static_cast<LAN*>(&MPInterface::Get());
}

}

extern "C"
{
JNIEXPORT jboolean JNICALL
Java_me_magnum_melonds_MultiplayerManager_nativeStartDiscovery(JNIEnv* env, jobject thiz)
{
    LAN* currentLan = getLanInterface();
    if (discoveryLan != nullptr && discoveryLan == currentLan)
        return JNI_TRUE;

    // A previous emulator session may have replaced the interface. Do not use
    // the old pointer in that case.
    discoveryLan = nullptr;
    discoveryOwnsInterface = false;

    if (currentLan == nullptr) {
        MPInterface::Set(MPInterface_LAN);
        currentLan = getLanInterface();
        discoveryOwnsInterface = true;
    }

    if (currentLan == nullptr) {
        discoveryOwnsInterface = false;
        return JNI_FALSE;
    }

    // A host session already opened its own discovery socket in StartHost, so
    // only bind one when it is missing. A client session never opens one, which
    // used to leave the in-game host list permanently empty.
    if (!currentLan->IsDiscovering() && !currentLan->StartDiscovery()) {
        if (discoveryOwnsInterface)
            MPInterface::Set(MPInterface_Dummy);
        discoveryOwnsInterface = false;
        return JNI_FALSE;
    }

    discoveryLan = currentLan;
    return JNI_TRUE;
}

JNIEXPORT jobjectArray JNICALL
Java_me_magnum_melonds_MultiplayerManager_nativeGetDiscoveredSessions(JNIEnv* env, jobject thiz)
{
    std::vector<std::string> sessions;

    LAN* lan = getLanInterface();
    // The game's own session browser never goes through startDiscovery, so an
    // active LAN session must be pumped here as well, otherwise the list stays
    // empty even though a host is advertising itself.
    if (lan != nullptr && lan->IsActive()) {
        // Process pending announcements and prune stale sessions
        lan->Process();

        for (const auto& entry : lan->GetDiscoveryList()) {
            u32 address = entry.first;
            const LAN::DiscoveryData& data = entry.second;

            char addressString[16];
            snprintf(addressString, sizeof(addressString), "%u.%u.%u.%u",
                     (address >> 24) & 0xFF,
                     (address >> 16) & 0xFF,
                     (address >> 8) & 0xFF,
                     address & 0xFF);

            std::string session = std::string(data.SessionName);
            session += "|";
            session += addressString;
            session += "|";
            session += std::to_string(static_cast<int>(data.NumPlayers));
            session += "|";
            session += std::to_string(static_cast<int>(data.MaxPlayers));

            sessions.push_back(session);
        }
    }

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(sessions.size()), stringClass, nullptr);
    for (size_t i = 0; i < sessions.size(); i++) {
        jstring sessionString = env->NewStringUTF(sessions[i].c_str());
        env->SetObjectArrayElement(result, static_cast<jsize>(i), sessionString);
        env->DeleteLocalRef(sessionString);
    }

    return result;
}

JNIEXPORT jint JNICALL
Java_me_magnum_melonds_MultiplayerManager_nativeGetSessionState(JNIEnv* env, jobject thiz)
{
    LAN* lan = getLanInterface();
    if (lan == nullptr || !lan->IsInSession())
        return 0;

    return lan->IsSessionHost() ? 1 : 2;
}

JNIEXPORT void JNICALL
Java_me_magnum_melonds_MultiplayerManager_nativeStopDiscovery(JNIEnv* env, jobject thiz)
{
    if (discoveryLan == nullptr)
        return;

    LAN* currentLan = getLanInterface();
    // A running session keeps its discovery socket so the in-game host list
    // keeps working after the settings screen is closed.
    if (currentLan == discoveryLan && !currentLan->IsInSession()) {
        currentLan->EndDiscovery();
        if (discoveryOwnsInterface)
            MPInterface::Set(MPInterface_Dummy);
    }

    discoveryLan = nullptr;
    discoveryOwnsInterface = false;
}

JNIEXPORT jstring JNICALL
Java_me_magnum_melonds_MultiplayerManager_nativeGetLobbyInfo(JNIEnv* env, jobject thiz)
{
    LAN* lan = getLanInterface();
    if (lan == nullptr || !lan->IsActive())
        return env->NewStringUTF("0|0|0|0");

    // Keep the advertised host list fresh while the emulator is paused behind the
    // lobby dialog (the emulation loop is what normally pumps discovery).
    lan->Process();

    const int hosts = static_cast<int>(lan->GetDiscoveryList().size());
    const bool inSession = lan->IsInSession();

    char info[64];
    snprintf(info, sizeof(info), "%d|%d|%d|%d",
             inSession ? (lan->IsSessionHost() ? 1 : 2) : 0,
             inSession ? lan->GetNumPlayers() : 0,
             inSession ? lan->GetMaxPlayers() : 0,
             hosts);

    return env->NewStringUTF(info);
}

JNIEXPORT jobjectArray JNICALL
Java_me_magnum_melonds_MultiplayerManager_nativeGetPlayers(JNIEnv* env, jobject thiz)
{
    std::vector<std::string> players;

    LAN* lan = getLanInterface();
    if (lan != nullptr && lan->IsInSession()) {
        for (const auto& player : lan->GetPlayerList()) {
            char entry[96];
            snprintf(entry, sizeof(entry), "%s|%u|%d|%d",
                     player.Name, player.Ping, static_cast<int>(player.Status),
                     player.IsLocalPlayer ? 1 : 0);
            players.push_back(entry);
        }
    }

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(players.size()), stringClass, nullptr);
    for (size_t i = 0; i < players.size(); i++) {
        jstring playerString = env->NewStringUTF(players[i].c_str());
        env->SetObjectArrayElement(result, static_cast<jsize>(i), playerString);
        env->DeleteLocalRef(playerString);
    }

    return result;
}

JNIEXPORT jboolean JNICALL
Java_me_magnum_melonds_MultiplayerManager_nativeLeaveSession(JNIEnv* env, jobject thiz)
{
    LAN* lan = getLanInterface();
    if (lan == nullptr || !lan->IsActive())
        return JNI_FALSE;

    // Safe here because the emulator is paused while the lobby is opened
    lan->EndSession();
    // Keep scanning so the host list keeps updating after leaving
    lan->StartDiscovery();
    return JNI_TRUE;
}
}
