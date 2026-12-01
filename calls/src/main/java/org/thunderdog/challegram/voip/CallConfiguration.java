/*
 * Adapted for PaperChat from Telegram X (https://github.com/TGX-Android/Telegram-X), GPLv3.
 * Same package and member names: the native layer (tgvoip.cpp) looks them up by name.
 */
package org.thunderdog.challegram.voip;

import org.drinkless.tdlib.TdApi;

public class CallConfiguration {
  public static final int DATA_SAVING_NEVER = 0;

  public final TdApi.CallStateReady state;
  public final boolean isOutgoing;
  public final String persistentStateFilePath;
  public final String logFilePath;
  public final String statsLogFilePath;
  public final long packetTimeoutMs;
  public final long connectTimeoutMs;
  public final int dataSavingOption;
  public final boolean forceTcp;
  public final Socks5Proxy proxy;
  public final boolean enableAcousticEchoCanceler;
  public final boolean enableNoiseSuppressor;
  public final boolean enableAutomaticGainControl;
  public final boolean enableStunMarking;
  public final boolean enableH265Encoder, enableH265Decoder;
  public final boolean enableH264Encoder, enableH264Decoder;

  public CallConfiguration (TdApi.CallStateReady state, boolean isOutgoing, String persistentStateFilePath,
                            String logFilePath, long packetTimeoutMs, long connectTimeoutMs) {
    this.state = state;
    this.isOutgoing = isOutgoing;
    this.persistentStateFilePath = persistentStateFilePath;
    this.logFilePath = logFilePath;
    this.statsLogFilePath = null;
    this.packetTimeoutMs = packetTimeoutMs;
    this.connectTimeoutMs = connectTimeoutMs;
    this.dataSavingOption = DATA_SAVING_NEVER;
    this.forceTcp = false;
    this.proxy = null;
    // The phone's own echo canceller / noise suppressor when available, as Telegram does.
    this.enableAcousticEchoCanceler = true;
    this.enableNoiseSuppressor = true;
    this.enableAutomaticGainControl = true;
    this.enableStunMarking = false;
    this.enableH265Encoder = false;
    this.enableH265Decoder = false;
    this.enableH264Encoder = true;
    this.enableH264Decoder = true;
  }
}
