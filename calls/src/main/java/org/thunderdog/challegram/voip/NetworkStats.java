/*
 * Adapted for PaperChat from Telegram X (https://github.com/TGX-Android/Telegram-X), GPLv3.
 * Same package and member names: the native layer (tgvoip.cpp) looks them up by name.
 */
package org.thunderdog.challegram.voip;

public class NetworkStats {
  public long bytesSentWifi, bytesRecvdWifi, bytesSentMobile, bytesRecvdMobile;

  public NetworkStats () { }

  public NetworkStats (long bytesSentWifi, long bytesRecvdWifi, long bytesSentMobile, long bytesRecvdMobile) {
    this.bytesSentWifi = bytesSentWifi;
    this.bytesRecvdWifi = bytesRecvdWifi;
    this.bytesSentMobile = bytesSentMobile;
    this.bytesRecvdMobile = bytesRecvdMobile;
  }
}
