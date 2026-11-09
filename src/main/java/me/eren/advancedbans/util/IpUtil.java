package me.eren.advancedbans.util;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;

public final class IpUtil {

    private IpUtil() {
    }

    public static InetAddress parse(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        try {
            String trimmed = ip.trim();
            if (trimmed.startsWith("/")) {
                trimmed = trimmed.substring(1);
            }
            InetAddress addr = InetAddress.getByName(trimmed);
            return addr;
        } catch (UnknownHostException e) {
            return null;
        }
    }

    public static boolean isIpv6(InetAddress addr) {
        return addr instanceof Inet6Address;
    }

    public static boolean isIpv6(String ip) {
        InetAddress addr = parse(ip);
        return addr instanceof Inet6Address;
    }

    public static String normalizeKey(String ip, int ipv6PrefixLength) {
        if (ip == null || ip.isBlank()) {
            return "";
        }
        String trimmed = ip.trim();
        InetAddress addr = parse(trimmed);
        if (addr == null) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
        if (addr instanceof Inet6Address) {
            int prefix = Math.max(0, Math.min(128, ipv6PrefixLength));
            byte[] bytes = addr.getAddress();
            int fullBytes = prefix / 8;
            int modBits = prefix % 8;
            byte[] masked = new byte[16];
            for (int i = 0; i < 16; i++) {
                byte b = i < bytes.length ? bytes[i] : 0;
                if (i < fullBytes) {
                    masked[i] = b;
                } else if (i == fullBytes && modBits != 0) {
                    masked[i] = (byte) (b & (0xFF << (8 - modBits)));
                } else {
                    masked[i] = 0;
                }
            }
            return formatIpv6(masked) + "/" + prefix;
        }
        return addr.getHostAddress();
    }

    static String formatIpv6(byte[] bytes) {
        int[] groups = new int[8];
        for (int i = 0; i < 8; i++) {
            int hi = (bytes[2 * i] & 0xFF);
            int lo = (bytes[2 * i + 1] & 0xFF);
            groups[i] = (hi << 8) | lo;
        }
        int bestStart = -1;
        int bestLen = 0;
        int curStart = -1;
        int curLen = 0;
        for (int i = 0; i < 8; i++) {
            if (groups[i] == 0) {
                if (curStart < 0) {
                    curStart = i;
                    curLen = 1;
                } else {
                    curLen++;
                }
                if (curLen > bestLen) {
                    bestLen = curLen;
                    bestStart = curStart;
                }
            } else {
                curStart = -1;
                curLen = 0;
            }
        }
        if (bestLen < 2) {
            bestStart = -1;
            bestLen = 0;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == bestStart) {
                sb.append("::");
                i += bestLen - 1;
                if (i >= 7) {
                    break;
                }
                continue;
            }
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ':') {
                sb.append(":");
            }
            sb.append(Integer.toHexString(groups[i]));
        }
        return sb.toString();
    }

    public static boolean isPrivateOrLoopback(String ip) {
        InetAddress addr = parse(ip);
        if (addr == null) {
            return false;
        }
        return addr.isLoopbackAddress() || addr.isSiteLocalAddress();
    }

    public static String maskForDisplay(String ip, boolean canSeeFull) {
        if (canSeeFull) {
            return ip;
        }
        if (ip == null || ip.isBlank()) {
            return ip;
        }
        InetAddress addr = parse(ip);
        if (addr == null) {
            return "x.x.x.x";
        }
        if (addr instanceof Inet6Address) {
            String host = addr.getHostAddress().toLowerCase(Locale.ROOT);
            String[] groups = host.split(":");
            String first = groups.length > 0 ? groups[0] : "";
            String second = groups.length > 1 ? groups[1] : "";
            return first + ":" + second + ":x:x:x:x:x:x";
        }
        byte[] bytes = addr.getAddress();
        if (bytes.length == 4) {
            return (bytes[0] & 0xFF) + "." + (bytes[1] & 0xFF) + ".x.x";
        }
        return addr.getHostAddress();
    }
}
