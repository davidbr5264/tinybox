package top.niunaijun.blackbox.utils;

import java.io.File;

/**
 * TinyBox patch: the upstream implementation uploaded device info and the process logcat to a
 * third-party HTTP endpoint. That network code has been removed. The class is kept only so that
 * existing call sites still compile; it never touches the network.
 */
public class LogSender {
    public static String send(String chatId, File logFile, String caption) {
        return "Log upload is disabled in this build.";
    }
}
