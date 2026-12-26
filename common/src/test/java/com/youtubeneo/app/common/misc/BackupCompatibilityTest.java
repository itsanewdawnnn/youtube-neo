package com.youtubeneo.app.common.misc;

import android.content.Context;
import android.os.Environment;

import com.youtubeneo.sharedutils.helpers.FileHelpers;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowEnvironment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Backup compatibility: backups in Documents/YouTubeNeoBackup and older ZIP layouts must be
 * discovered automatically and restored without deleting the source backup.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BackupCompatibilityTest {
    private static final String OLD_PACKAGE = "com.youtubeneo.old";

    private Context mContext;
    private File mMediaDir;
    private File mNewDir;

    @Before
    public void setUp() throws Exception {
        mContext = RuntimeEnvironment.getApplication();
        ShadowEnvironment.setExternalStorageState(Environment.MEDIA_MOUNTED);
        File documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
        deleteRecursively(documents);
        documents.mkdirs();
        mNewDir = new File(documents, BackupAndRestoreHelper.BACKUP_FOLDER_NAME);
        mNewDir.mkdirs();

        mMediaDir = FileHelpers.getExternalMediaDirectory(mContext);
        deleteRecursively(new File(mMediaDir, "data"));
        ensureDir(mContext.getCacheDir());
        ensureDir(mContext.getFilesDir());
        deleteRecursively(new File(mContext.getApplicationInfo().dataDir, "shared_prefs"));
    }

    @Test
    public void createsAndRestoresNewYouTubeNeoBackup() throws Exception {
        String pkg = mContext.getPackageName();
        String prefs = "<map><string name=\"mode\">new</string></map>";
        File zip = new File(mNewDir, "YouTubeNeoBackup_2026.zip");
        createBackupZip(zip, pkg, true, prefs, "new-file");
        assertTrue(zip.isFile());

        BackupAndRestoreManager manager = new BackupAndRestoreManager(mContext, true);
        List<String> names = listBackups(manager);
        assertTrue("new backup must be discovered: " + names, names.contains("YouTubeNeoBackup_2026.zip"));

        assertTrue(manager.restoreBackup("YouTubeNeoBackup_2026.zip"));

        assertEquals(prefs, read(prefFile(pkg)));
        assertEquals("new-file", read(new File(mContext.getFilesDir(), "state.txt")));
        assertTrue("restoring must not delete the source ZIP", zip.isFile());
    }

    @Test
    public void restoresBackupAfterPackageChange() throws Exception {
        String prefs = "<map><string name=\"mode\">other</string></map>";
        File zip = new File(mNewDir, "YouTubeNeoBackup_package_change.zip");
        createBackupZip(zip, OLD_PACKAGE, true, prefs, "old-file");

        BackupAndRestoreManager manager = new BackupAndRestoreManager(mContext, true);
        List<String> names = listBackups(manager);
        assertTrue("backup must be discovered: " + names, names.contains("YouTubeNeoBackup_package_change.zip"));

        assertTrue(manager.restoreBackup("YouTubeNeoBackup_package_change.zip"));

        String currentPkg = mContext.getPackageName();
        assertEquals(prefs, read(prefFile(currentPkg)));
        assertFalse("old package prefs name must be renamed", prefFile(OLD_PACKAGE).exists());
        assertEquals("old-file", read(new File(mContext.getFilesDir(), "state.txt")));
        assertTrue("restoring must not delete the source ZIP", zip.isFile());
    }

    @Test
    public void restoresLegacyZipWithoutDataRoot() throws Exception {
        String prefs = "<map><string name=\"mode\">old-root</string></map>";
        File zip = new File(mNewDir, "YouTubeNeoBackup_no_data_root.zip");
        createBackupZip(zip, OLD_PACKAGE, false, prefs, "old-root-file");

        BackupAndRestoreManager manager = new BackupAndRestoreManager(mContext, true);
        List<String> names = listBackups(manager);
        assertTrue(names.contains("YouTubeNeoBackup_no_data_root.zip"));

        assertTrue(manager.restoreBackup("YouTubeNeoBackup_no_data_root.zip"));

        assertEquals(prefs, read(prefFile(mContext.getPackageName())));
        assertEquals("old-root-file", read(new File(mContext.getFilesDir(), "state.txt")));
    }

    @Test
    public void restoresVeryOldZipWithPrefsAtRoot() throws Exception {
        String prefs = "<map><string name=\"mode\">flat</string></map>";
        File source = new File(mMediaDir, "flat_backup_source");
        write(new File(source, "shared_prefs/legacy_preferences.xml"), prefs);
        write(new File(source, "files/flat.txt"), "flat-file");
        File zip = new File(mNewDir, "YouTubeNeoBackup_flat.zip");
        zipFlat(source, zip);

        BackupAndRestoreManager manager = new BackupAndRestoreManager(mContext, true);
        List<String> names = listBackups(manager);
        assertTrue(names.contains("YouTubeNeoBackup_flat.zip"));

        assertTrue(manager.restoreBackup("YouTubeNeoBackup_flat.zip"));

        assertEquals(prefs, read(prefFile(mContext.getPackageName())));
        assertEquals("flat-file", read(new File(mContext.getFilesDir(), "flat.txt")));
    }

    @Test
    public void googleDriveRestoreListsFolders() {
        List<GDriveBackupManager.BackupFolder> merged = GDriveBackupManager.mergeBackupFolders(
                Arrays.asList("com.youtubeneo.app", "com.youtubeneo.app", "com.youtubeneo.beta"));

        assertEquals(2, merged.size());
        assertEquals("YouTubeNeoBackup", merged.get(0).root);
        assertEquals("com.youtubeneo.app", merged.get(0).label);
        assertEquals("YouTubeNeoBackup", merged.get(1).root);
        assertEquals("com.youtubeneo.beta", merged.get(1).label);
    }

    private static List<String> listBackups(BackupAndRestoreManager manager) {
        final List<String> names = new ArrayList<>();
        manager.getBackupNames(names::addAll);
        return names;
    }

    private void createBackupZip(File zip, String packageName, boolean withDataRoot,
                                 String prefs, String fileContent) throws IOException {
        File dataDir = new File(mMediaDir, "data");
        deleteRecursively(dataDir);
        File backupDir = new File(new File(dataDir, packageName), "Backup");
        write(new File(backupDir, "shared_prefs/" + packageName + "_preferences.xml"), prefs);
        write(new File(backupDir, "files/state.txt"), fileContent);
        if (withDataRoot) {
            ZipHelper2.zipDirectory(dataDir, zip);
        } else {
            ZipHelper2.zipDirectory(new File(dataDir, packageName), zip);
        }
        deleteRecursively(dataDir);
    }

    private File prefFile(String packageName) {
        return new File(new File(mContext.getApplicationInfo().dataDir, "shared_prefs"),
                packageName + "_preferences.xml");
    }

    private static void zipFlat(File sourceDir, File zip) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            zipFlatEntries(out, sourceDir, "");
        }
    }

    private static void zipFlatEntries(ZipOutputStream out, File file, String prefix) throws IOException {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    zipFlatEntries(out, child, prefix + child.getName() + "/");
                }
            }
        } else {
            out.putNextEntry(new ZipEntry(prefix.substring(0, prefix.length() - 1)));
            byte[] data = readBytes(file);
            out.write(data);
            out.closeEntry();
        }
    }

    private static void write(File file, String content) throws IOException {
        ensureDir(file.getParentFile());
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String read(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) file.length()];
            int read = 0;
            while (read < buffer.length) {
                int n = in.read(buffer, read, buffer.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            return new String(buffer, 0, read, StandardCharsets.UTF_8);
        }
    }

    private static byte[] readBytes(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) file.length()];
            int read = 0;
            while (read < buffer.length) {
                int n = in.read(buffer, read, buffer.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            byte[] result = new byte[read];
            System.arraycopy(buffer, 0, result, 0, read);
            return result;
        }
    }

    private static void ensureDir(File dir) {
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        file.delete();
    }
}
