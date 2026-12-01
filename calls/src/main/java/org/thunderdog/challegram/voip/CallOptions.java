/*
 * Adapted for PaperChat from Telegram X (https://github.com/TGX-Android/Telegram-X), GPLv3.
 * Same package and member names: the native layer (tgvoip.cpp) looks them up by name.
 */
package org.thunderdog.challegram.voip;

public class CallOptions {
  public int networkType;
  public boolean audioGainControlEnabled;
  public int echoCancellationStrength;
  public boolean isMicDisabled;

  public CallOptions (int networkType, boolean audioGainControlEnabled, int echoCancellationStrength, boolean isMicDisabled) {
    this.networkType = networkType;
    this.audioGainControlEnabled = audioGainControlEnabled;
    this.echoCancellationStrength = echoCancellationStrength;
    this.isMicDisabled = isMicDisabled;
  }
}
