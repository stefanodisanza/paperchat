/*
 * Adapted for PaperChat from Telegram X (https://github.com/TGX-Android/Telegram-X), GPLv3.
 * Same package and member names: the native layer (tgvoip.cpp) looks them up by name.
 */
package org.thunderdog.challegram.voip;

public class Socks5Proxy {
  public final String host, username, password;
  public final int port;

  public Socks5Proxy (String host, int port, String username, String password) {
    this.host = host; this.port = port; this.username = username; this.password = password;
  }
}
