package com.inject;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 查本进程打开的文件、被映射的文件、以及 App 自己的目录。 */
final class FileScanner {

    static class Item {
        final String path;
        final long size;
        final String note;

        Item(String p, long s, String n) {
            path = p;
            size = s;
            note = n;
        }
    }

    private FileScanner() {
    }

    /** /proc/self/fd 里当前打开的文件描述符 */
    static List<Item> openFiles() {
        List<Item> out = new ArrayList<Item>();
        try {
            File dir = new File("/proc/self/fd");
            File[] list = dir.listFiles();
            if (list == null) return out;
            for (File f : list) {
                String target;
                try {
                    target = f.getCanonicalPath();
                } catch (Throwable t) {
                    target = "?";
                }
                File tf = new File(target);
                long size = tf.length();
                out.add(new Item(target, size, "fd " + f.getName()));
            }
        } catch (Throwable t) {
            Log.i("BOInject", "fds: " + t);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return a.note.compareTo(b.note);
            }
        });
        return out;
    }

    /** /proc/self/maps 里被映射到内存的文件（去重） */
    static List<Item> mappedFiles() {
        List<Item> out = new ArrayList<Item>();
        Set<String> seen = new LinkedHashSet<String>();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/maps"), 8192);
            String line;
            long total = 0;
            while ((line = br.readLine()) != null) {
                String[] p = line.trim().split("\\s+", 6);
                if (p.length < 6) continue;
                String path = p[5];
                if (!path.startsWith("/")) continue;
                if (!seen.add(path)) continue;
                total++;
                if (total > 5000) break;
                File f = new File(path);
                out.add(new Item(path, f.length(), p[1]));
            }
        } catch (Throwable t) {
            Log.i("BOInject", "maps: " + t);
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (Throwable ignore) {
                }
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return a.path.compareTo(b.path);
            }
        });
        return out;
    }

    /** App 自己的目录（files/cache/db/prefs/外置） */
    static List<Item> appDirs(Context ctx) {
        List<Item> root = new ArrayList<Item>();
        File[] dirs = new File[]{
                ctx.getFilesDir(),
                ctx.getCacheDir(),
                ctx.getNoBackupFilesDir(),
                ctx.getExternalFilesDir(null),
                ctx.getExternalCacheDir(),
        };
        for (File d : dirs) {
            if (d == null) continue;
            root.add(new Item(d.getAbsolutePath(), sizeOf(d), "目录"));
        }
        String[] sub = {"databases", "shared_prefs"};
        for (String name : sub) {
            File d = new File(ctx.getDataDir(), name);
            if (d.exists()) root.add(new Item(d.getAbsolutePath(), sizeOf(d), "目录"));
        }
        return root;
    }

    static long sizeOf(File f) {
        try {
            if (f == null) return 0;
            if (!f.isDirectory()) return f.length();
            long total = 0;
            File[] kids = f.listFiles();
            if (kids == null) return 0;
            for (File k : kids) total += sizeOf(k);
            return total;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 读文件开头作为预览（最多 8KB） */
    static String preview(File f) {
        try {
            if (f == null || !f.exists() || !f.isFile()) return null;
            if (f.length() > 8L * 1024 * 1024) return "<文件较大: " + human(f.length()) + ">";
            byte[] buf = new byte[(int) Math.min(8192, f.length())];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int off = 0;
                while (off < buf.length) {
                    int n = in.read(buf, off, buf.length - off);
                    if (n <= 0) break;
                    off += n;
                }
            } finally {
                in.close();
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : buf) {
                int c = b & 0xFF;
                if (c < 0x20 && c != '\n' && c != '\r' && c != '\t') {
                    return "<二进制文件: " + human(f.length()) + ">";
                }
                sb.append((char) c);
            }
            return sb.toString();
        } catch (Throwable t) {
            return "<读取失败: " + t + ">";
        }
    }

    static String human(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB", n / 1024.0);
        return String.format(java.util.Locale.US, "%.1f MB", n / 1048576.0);
    }

    /** 列出目录下一层子项 */
    static List<Item> listDir(File dir) {
        List<Item> out = new ArrayList<Item>();
        try {
            File[] kids = dir.listFiles();
            if (kids == null) return out;
            for (File k : kids) {
                out.add(new Item(k.getAbsolutePath(), sizeOf(k), k.isDirectory() ? "目录" : "文件"));
            }
        } catch (Throwable t) {
            Log.i("BOInject", "listDir: " + t);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return a.path.compareTo(b.path);
            }
        });
        return out;
    }

    /** 读取文本文件（限大小 8MB） */
    static String readText(File f) {
        if (f == null || !f.isFile() || f.length() > 8L * 1024 * 1024) {
            return "<无法读取: 文件不存在或超过 8MB>";
        }
        StringBuilder sb = new StringBuilder();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(f), 8192);
            char[] buf = new char[8192];
            int n;
            while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
        } catch (Throwable t) {
            return "<读取失败: " + t + ">";
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignore) {}
        }
        return sb.toString();
    }

    /** 写回文本文件（调用方负责权限/路径限制） */
    static boolean writeText(File f, String text) {
        java.io.FileWriter fw = null;
        try {
            fw = new java.io.FileWriter(f, false);
            fw.write(text);
            fw.flush();
            return true;
        } catch (Throwable t) {
            Log.i("BOInject", "writeText: " + t);
            return false;
        } finally {
            if (fw != null) try { fw.close(); } catch (Throwable ignore) {}
        }
    }

    /** 删除文件（调用方负责路径限制） */
    static boolean deleteFile(File f) {
        try {
            if (f == null) return false;
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) {
                    for (File k : kids) {
                        if (!deleteFile(k)) return false;
                    }
                }
            }
            return f.delete();
        } catch (Throwable t) {
            Log.i("BOInject", "deleteFile: " + t);
            return false;
        }
    }

    /** 目录列表，按文件名过滤（大小写不敏感） */
    static List<Item> listDir(File dir, String filter) {
        List<Item> all = listDir(dir);
        if (filter == null || filter.trim().isEmpty()) return all;
        String q = filter.trim().toLowerCase(java.util.Locale.US);
        List<Item> out = new ArrayList<Item>();
        for (Item i : all) {
            if (i.path.toLowerCase(java.util.Locale.US).contains(q)) out.add(i);
        }
        return out;
    }
}
