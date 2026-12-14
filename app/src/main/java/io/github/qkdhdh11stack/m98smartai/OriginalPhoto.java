package io.github.qkdhdh11stack.m98smartai;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Rules shared by the Wi-Fi importer and the two BLE receivers. */
final class OriginalPhoto {
    private OriginalPhoto() {}
    // When the device has not supplied an exact name, let Android offer matching
    // family devices for explicit selection. Never embed a particular unit's SSID.
    static final String M98_PREFIX = "DH-Tw";
    private static final Pattern PHOTO = Pattern.compile(
            "(?i)(?:[a-z0-9_-]+/){0,6}[a-z0-9_-][a-z0-9_.-]*\\.jpe?g");

    static String path(String value) {
        if (value == null || value.length() > 240) return null;
        String name = value.startsWith("/") ? value.substring(1) : value;
        if (!PHOTO.matcher(name).matches() || name.contains("..")) return null;
        return name;
    }

    static boolean fullSize(int width, int height) {
        return Math.min(width, height) >= 600 && Math.max(width, height) >= 800
                && Math.max(width, height) <= 6000 && (long) width * height <= 24_000_000L;
    }

    static boolean complete(byte[] image) {
        if (image == null || image.length < 100 || image.length > 12_000_000
                || (image[0] & 255) != 0xff || (image[1] & 255) != 0xd8) return false;
        int end = image.length;
        while (end > image.length - 4 && image[end - 1] == 0) end--;
        return (image[end - 2] & 255) == 0xff && (image[end - 1] & 255) == 0xd9;
    }

    // Several devices add a length byte, status prefix or trailing NUL to the SSID.
    static String mediaSsid(byte[] packet) {
        if (packet == null || packet.length < 7) return null;
        String value = new String(packet, 5, packet.length - 6, StandardCharsets.UTF_8);
        int marker = value.indexOf(M98_PREFIX);
        if (marker < 0) marker = value.indexOf("DH-WIFI");
        if (marker >= 0) value = value.substring(marker);
        int nul = value.indexOf(0);
        if (nul >= 0) value = value.substring(0, nul);
        value = value.trim();
        if (value.length() < 3 || value.getBytes(StandardCharsets.UTF_8).length > 32
                || value.indexOf(0xfffd) >= 0) return null;
        for (int i = 0; i < value.length(); i++)
            if (Character.isISOControl(value.charAt(i))) return null;
        return value;
    }
}
