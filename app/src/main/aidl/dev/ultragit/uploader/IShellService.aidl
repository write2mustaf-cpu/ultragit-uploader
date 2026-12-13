package dev.ultragit.uploader;

interface IShellService {
    String exec(String command);
    boolean copyFile(String source, String target);
}
