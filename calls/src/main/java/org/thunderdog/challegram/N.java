/*
 * Adapted for PaperChat from Telegram X (https://github.com/TGX-Android/Telegram-X), GPLv3.
 * Same package and member names: the native layer (tgvoip.cpp) looks them up by name.
 */
package org.thunderdog.challegram;

public final class N {
  private N () { }

  static {
    System.loadLibrary("tgcallsjni");
  }

  /** Versions of the call protocol this engine speaks (for TdApi.CallProtocol.libraryVersions). */
  public static native String[] getTgCallsVersions ();
}
