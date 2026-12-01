/*
 * Adapted for PaperChat from Telegram X (https://github.com/TGX-Android/Telegram-X), GPLv3.
 * Same package and member names: the native layer (tgvoip.cpp) looks them up by name.
 */
package org.thunderdog.challegram.voip;

import androidx.annotation.Keep;

/** One running call: the native tgcalls instance. Events come back on the engine's threads. */
@SuppressWarnings("JavaJniMissingFunction")
public class TgCallsController {
  /** What PaperChat hears from the engine. */
  public interface Listener {
    void onStateChanged (int state);
    void onSignalBars (int bars);
    void onSignalingData (byte[] data);
    void onStopped ();
  }

  /** Engine states (tgcalls::State): waiting, connected, failed, reconnecting. */
  public static final int STATE_WAIT_INIT = 1, STATE_WAIT_INIT_ACK = 2, STATE_ESTABLISHED = 3, STATE_FAILED = 4, STATE_RECONNECTING = 5;
  /** Network types (CallNetworkType). */
  public static final int NETWORK_UNKNOWN = 0, NETWORK_GPRS = 1, NETWORK_EDGE = 2, NETWORK_3G = 3, NETWORK_HSPA = 4,
    NETWORK_LTE = 5, NETWORK_WIFI = 6, NETWORK_ETHERNET = 7;

  static {
    org.thunderdog.challegram.N.getTgCallsVersions(); // loads the library
  }

  private final Listener listener;
  private long nativePtr;

  public TgCallsController (String version, CallConfiguration configuration, CallOptions options, Listener listener) {
    this.listener = listener;
    this.nativePtr = newInstance(version, configuration, options);
    if (nativePtr == 0) throw new IllegalStateException("tgcalls instance not created");
  }

  public static String[] versions () {
    return org.thunderdog.challegram.N.getTgCallsVersions();
  }

  private native long newInstance (String version, CallConfiguration configuration, CallOptions options);
  private native long preferredConnectionId (long ptr);
  private native String lastError (long ptr);
  private native String debugLog (long ptr);
  private native void fetchNetworkStats (long ptr, NetworkStats out);
  private native void processIncomingSignalingData (long ptr, byte[] buffer);
  private native void updateNetworkType (long ptr, int newType);
  private native void updateMicrophoneDisabled (long ptr, boolean isDisabled);
  private native void updateEchoCancellationStrength (long ptr, int strength);
  private native void updateAudioOutputGainControlEnabled (long ptr, boolean isEnabled);
  private native void destroyInstance (long ptr);

  public synchronized void receiveSignalingData (byte[] data) { if (nativePtr != 0) processIncomingSignalingData(nativePtr, data); }
  public synchronized void setMicrophoneMuted (boolean muted) { if (nativePtr != 0) updateMicrophoneDisabled(nativePtr, muted); }
  public synchronized void setNetworkType (int type) { if (nativePtr != 0) updateNetworkType(nativePtr, type); }
  public synchronized String getLastError () { return nativePtr != 0 ? lastError(nativePtr) : null; }
  public synchronized long getConnectionId () { return nativePtr != 0 ? preferredConnectionId(nativePtr) : 0; }

  public synchronized void destroy () {
    if (nativePtr != 0) {
      destroyInstance(nativePtr);
      nativePtr = 0;
    }
  }

  // ---- Called from tgvoip.cpp ----

  @Keep protected final void handleStateChange (int state) { listener.onStateChanged(state); }
  @Keep protected final void handleSignalBarsChange (int count) { listener.onSignalBars(count); }
  @Keep protected final void handleAudioLevelChange (float audioLevel) { }
  @Keep protected final void handleRemoteMediaStateChange (int audioState, int videoState) { }
  @Keep protected final void handleEmittedSignalingData (byte[] buffer) { listener.onSignalingData(buffer); }
  @Keep protected final void handleStop (NetworkStats totalStats, String debugLog) { listener.onStopped(); }
}
