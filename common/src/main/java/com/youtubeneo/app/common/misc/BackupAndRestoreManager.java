package com.youtubeneo.app.common.misc;

import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build.VERSION;
import android.os.Environment;
import android.os.Handler;
import android.provider.MediaStore;

import com.youtubeneo.sharedutils.helpers.AppInfoHelpers;
import com.youtubeneo.sharedutils.helpers.FileHelpers;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.helpers.MessageHelpers;
import com.youtubeneo.sharedutils.helpers.PermissionHelpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.R;
import com.youtubeneo.app.common.prefs.GeneralData;
import com.youtubeneo.app.common.prefs.HiddenPrefs;
import com.youtubeneo.app.common.utils.Utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.reactivex.disposables.Disposable;

public class BackupAndRestoreManager implements MotherActivity.OnPermissions {
    private static final String TAG = BackupAndRestoreManager.class.getSimpleName();
    private static final String BACKUP_DIR_NAME = "Backup";
    public static final String LOCAL_BACKUP_ZIP_NAME = "YouTubeNeoBackup.zip";
    private final Context mContext;
    private static final String SHARED_PREFS_SUBDIR = "shared_prefs";
    private static final String FILES_SUBDIR = "files";
    private final File mSharedPrefsDir;
    private final File mFilesDir;
    private final List<File> mBackupDirs;
    private final Map<String, BackupSource> mBackupSources;
    private final BackupAndRestoreHelper mHelper;
    private final boolean mForceApi30;
    private Runnable mPendingHandler;
    private Disposable mZipAction;

    public interface OnBackupNames {
        void onBackupNames(List<String> backupNames);
    }

    private static final class BackupSource {
        final String zipName;
        final File file;
        final Uri uri;
        final boolean zip;
        final long modified;
        final String key;

        BackupSource(String zipName, File file, Uri uri, boolean zip, long modified, String key) {
            this.zipName = zipName;
            this.file = file;
            this.uri = uri;
            this.zip = zip;
            this.modified = modified;
            this.key = key;
        }
    }

    public BackupAndRestoreManager(Context context) {
        this(context, false);
    }

    public BackupAndRestoreManager(Context context, boolean forceApi30) {
        mContext = context;
        mForceApi30 = forceApi30;

        mHelper = new BackupAndRestoreHelper(context);

        mSharedPrefsDir = new File(mContext.getApplicationInfo().dataDir, SHARED_PREFS_SUBDIR);
        mFilesDir = FileHelpers.getFilesDir(context);

        mBackupDirs = new ArrayList<>();
        mBackupSources = new LinkedHashMap<>();
    }

    private void initBackupDirs() {
        if (!mBackupDirs.isEmpty()) {
            return;
        }

        File externalDir = getExternalStorageDirectory();
        // Main backup dir
        mBackupDirs.add(createBackupDir(new File(externalDir, String.format("data/%s", mContext.getPackageName()))));

        File dataDir = new File(externalDir, "data");

        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }

        File[] appDirs = dataDir.listFiles();

        if (appDirs == null) {
            return;
        }

        // Fallback dirs: in case multiple app flavors installed
        for (File appDir : appDirs) {
            File backupDir = createBackupDir(appDir);
            if (!mBackupDirs.contains(backupDir)) {
                mBackupDirs.add(backupDir);
            }
        }
    }

    private File createBackupDir(File appDir) {
        return new File(appDir, BACKUP_DIR_NAME);
    }

    private File getExternalStorageDirectory() {
        File result;

        if (hasAccessOnlyToAppFolders()) {
            result = FileHelpers.getExternalMediaDirectory(mContext);
        } else {
            result = Environment.getExternalStorageDirectory();
        }

        return result;
    }

    public void checkPermAndRestore() {
        List<String> backupNames = getBackupNames();

        if (!backupNames.isEmpty()) {
            checkPermAndRestore(backupNames.get(0));
        }
    }

    public void checkPermAndRestore(String backupName) {
        if (backupName == null) {
            return;
        }

        if (FileHelpers.isExternalStorageReadable()) {
            if (hasStoragePermissions(mContext)) {
                performRestore(backupName);
            } else {
                mPendingHandler = () -> performRestore(backupName);
                verifyStoragePermissionsAndReturn();
            }
        }
    }

    public void checkPermAndBackup() {
        if (FileHelpers.isExternalStorageWritable()) {
            if (hasStoragePermissions(mContext)) {
                backupData();
            } else {
                mPendingHandler = this::backupData;
                verifyStoragePermissionsAndReturn();
            }
        }
    }

    public void backupData() {
        Log.d(TAG, "App has been updated or installed. Doing data backup...");

        File currentBackup = getBackup();

        if (currentBackup == null || !hasStoragePermissions(mContext)) {
            Log.d(TAG, "Oops. Backup location not writable.");
            return;
        }

        backupToDir(currentBackup);

        if (hasAccessOnlyToAppFolders()) {
            mHelper.exportAppMediaFolder();
        } else {
            RxHelper.disposeActions(mZipAction);
            mZipAction = RxHelper.runAsync(this::saveDataToZip);
        }
    }

    public void backupToDir(File target) {
        if (target.isDirectory()) { // plain sdcard storage
            // remove old backup <app_id>/Backup
            FileHelpers.delete(target);
        }

        if (mSharedPrefsDir.isDirectory() && !FileHelpers.isEmpty(mSharedPrefsDir)) {
            File destination = new File(target, mSharedPrefsDir.getName());
            FileHelpers.copy(mSharedPrefsDir, destination, file -> Helpers.endsWithAny(file.getName(), Utils.BACKUP_PREFS), null);

            // Don't store unique id
            FileHelpers.delete(new File(destination, HiddenPrefs.SHARED_PREFERENCES_NAME + ".xml"));
        }

        if (mFilesDir.isDirectory() && !FileHelpers.isEmpty(mFilesDir)) {
            File destination = new File(target, mFilesDir.getName());
            FileHelpers.copy(mFilesDir, destination, null, dir -> Helpers.equalsAny(dir.getName(), Utils.BACKUP_DIRS));
        }
    }

    private void performRestore(String backupName) {
        Log.d(TAG, "App just updated. Restoring data...");

        if (restoreBackup(backupName)) {
            MessageHelpers.showMessage(mContext, R.string.msg_done);

            // NOTE: Don't restart the app, just kill. The reboot will broke the files.
            // To apply settings we need to kill the app
            new Handler(mContext.getMainLooper()).postDelayed(() -> Runtime.getRuntime().exit(0), 1_000);
        } else {
            Log.d(TAG, "Oops. Backup folder is empty.");
            MessageHelpers.showLongMessage(mContext, "Oops. Backup folder is empty.");
        }
    }

    /**
     * Restores the selected entry without UI or killing the process. Used by {@link #performRestore}
     * and by compatibility tests.
     */
    boolean restoreBackup(String backupName) {
        if (backupName == null) {
            return false;
        }

        BackupSource source = mBackupSources.get(backupName);
        if (source == null) {
            refreshBackupSources();
            source = mBackupSources.get(backupName);
        }

        return source != null && restoreSource(source, backupName);
    }

    private boolean restoreSource(BackupSource source, String label) {
        if (!source.zip) {
            return applyBackupDir(source.file);
        }

        File tempZip = null;
        try {
            tempZip = copyZipToTemp(source);
            if (tempZip == null) {
                Log.d(TAG, "Oops. Backup ZIP can't be read: %s", label);
                return false;
            }

            mHelper.unpackTempZip(tempZip);
            tempZip = null; // unpackTempZip deletes the temporary copy
            File backupDir = findExtractedBackupDir();
            return backupDir != null && applyBackupDir(backupDir);
        } catch (Exception e) {
            Log.e(TAG, "Restore from %s failed: %s", label, e.getMessage());
            return false;
        } finally {
            if (tempZip != null && tempZip.exists()) {
                tempZip.delete();
            }
        }
    }

    private File copyZipToTemp(BackupSource source) throws Exception {
        File tempZip = new File(mContext.getCacheDir(), "restore_backup.zip");
        if (tempZip.exists()) {
            tempZip.delete();
        }

        if (source.uri != null) {
            try (InputStream input = mContext.getContentResolver().openInputStream(source.uri)) {
                if (input == null) {
                    return null;
                }
                try (OutputStream output = new FileOutputStream(tempZip)) {
                    byte[] buffer = new byte[8192];
                    int len;
                    while ((len = input.read(buffer)) != -1) {
                        output.write(buffer, 0, len);
                    }
                }
            }
            return tempZip;
        }

        if (source.file != null && source.file.isFile()) {
            FileHelpers.copy(source.file, tempZip);
            return tempZip.exists() ? tempZip : null;
        }

        return null;
    }

    private File findExtractedBackupDir() {
        File mediaData = new File(FileHelpers.getExternalMediaDirectory(mContext), "data");
        File preferred = new File(new File(mediaData, mContext.getPackageName()), BACKUP_DIR_NAME);
        if (isValidBackupDir(preferred)) {
            return preferred;
        }

        File[] appDirs = mediaData.listFiles();
        if (appDirs != null) {
            for (File appDir : appDirs) {
                File backupDir = new File(appDir, BACKUP_DIR_NAME);
                if (isValidBackupDir(backupDir)) {
                    return backupDir;
                }
            }
        }

        return null;
    }

    private boolean isValidBackupDir(File backupDir) {
        return backupDir != null && backupDir.isDirectory()
                && !FileHelpers.isEmpty(new File(backupDir, SHARED_PREFS_SUBDIR));
    }

    /**
     * Applies an extracted backup dir to the app data dirs. Package-private for tests.
     */
    boolean applyBackupDir(File currentBackup) {
        if (!isValidBackupDir(currentBackup)) {
            return false;
        }

        File sharedPrefsBackupDir = new File(currentBackup, SHARED_PREFS_SUBDIR);
        File filesBackupDir = new File(currentBackup, FILES_SUBDIR);

        if (mSharedPrefsDir.isDirectory()) {
            // remove old data
            FileHelpers.delete(mSharedPrefsDir);
        }

        FileHelpers.copy(sharedPrefsBackupDir, mSharedPrefsDir);
        FileHelpers.copy(filesBackupDir, mFilesDir);
        fixFileNames(mSharedPrefsDir);
        return true;
    }

    /**
     * Fix file names from other app versions
     */
    private void fixFileNames(File dataDir) {
        Collection<File> files = FileHelpers.listFileTree(dataDir);

        String suffix = "_preferences.xml";
        String targetName = mContext.getPackageName() + suffix;

        for (File file : files) {
            if (file.getName().endsWith(suffix) && !file.getName().endsWith(targetName)) {
                FileHelpers.copy(file, new File(file.getParentFile(), targetName));
                FileHelpers.delete(file);
            }
        }
    }

    private void verifyStoragePermissionsAndReturn() {
        if (mContext instanceof MotherActivity) {
            ((MotherActivity) mContext).addOnPermissions(this);

            PermissionHelpers.verifyStoragePermissions(mContext);
        }
    }

    private File getBackup() {
        File currentBackup = null;

        for (File backupDir : getBackupDirs()) {
            currentBackup = backupDir;
            break;
        }

        return currentBackup;
    }

    @Override
    public void onPermissions(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == PermissionHelpers.REQUEST_EXTERNAL_STORAGE) {
            if (grantResults.length >= 1 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "REQUEST_EXTERNAL_STORAGE permission has been granted");

                if (mPendingHandler != null) {
                    mPendingHandler.run();
                    mPendingHandler = null;
                }
            }
        }
    }

    public String getBackupRootPath() {
        // NOTE: Android 11+ only backup through the file manager (no shared dir)
        if (hasAccessOnlyToAppFolders() && VERSION.SDK_INT > 29) {
            String backupZipName = GeneralData.instance(mContext).getBackupZipName();
            backupZipName = backupZipName != null ? "/" + backupZipName : "";
            return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).getAbsolutePath()
                    + "/" + BackupAndRestoreHelper.BACKUP_FOLDER_NAME + backupZipName;
        }

        return getRestoreRootPath();
    }

    public String getRestoreRootPath() {
        // NOTE: Android 11+ only restore through the file manager (no shared dir)
        if (hasAccessOnlyToAppFolders()) {
            return getExternalStorageDirectory().toString();
        }

        return String.format("%s/data", getExternalStorageDirectory());
    }

    public void getBackupNames(OnBackupNames callback) {
        if (FileHelpers.isExternalStorageReadable()) {
            if (hasStoragePermissions(mContext)) {
                callback.onBackupNames(getBackupNames());
            } else {
                mPendingHandler = () -> callback.onBackupNames(getBackupNames());
                verifyStoragePermissionsAndReturn();
            }
        }
    }

    /**
     * Finds backups in the current app storage and automatically in Documents/YouTubeNeoBackup.
     * ZIPs are not unpacked until the user picks one (and original ZIPs are never deleted).
     */
    private List<String> getBackupNames() {
        refreshBackupSources();
        return new ArrayList<>(mBackupSources.keySet());
    }

    private void refreshBackupSources() {
        mBackupSources.clear();

        for (File backupDir : getBackupDirs()) {
            File parentFile = backupDir.getParentFile();
            if (parentFile != null && backupDir.exists()) {
                String key = "dir:" + canonicalPath(backupDir);
                mBackupSources.put(parentFile.getName(),
                        new BackupSource(null, backupDir, null, false, backupDir.lastModified(), key));
            }
        }

        List<BackupSource> zips = new ArrayList<>();

        // ZIPs in the app media dir (previously copied there or left by an interrupted "Open with").
        File mediaDir = FileHelpers.getExternalMediaDirectory(mContext);
        File[] mediaFiles = mediaDir.listFiles();
        if (mediaFiles != null) {
            for (File file : mediaFiles) {
                if (file.isFile() && isZip(file.getName())) {
                    zips.add(new BackupSource(file.getName(), file, null, true, file.lastModified(),
                            "media:" + canonicalPath(file)));
                }
            }
        }

        if (VERSION.SDK_INT >= 29) {
            zips.addAll(queryDocumentBackups());
        }
        zips.addAll(scanDocumentBackupFolders());

        if (!hasAccessOnlyToAppFolders()) {
            File root = Environment.getExternalStorageDirectory();
            addRootZip(zips, new File(root, LOCAL_BACKUP_ZIP_NAME));
        }

        // Deduplicate the same file found by both MediaStore and a direct directory scan.
        Map<String, BackupSource> uniqueZips = new LinkedHashMap<>();
        for (BackupSource zip : zips) {
            if (!uniqueZips.containsKey(zip.key)) {
                uniqueZips.put(zip.key, zip);
            }
        }

        List<BackupSource> sortedZips = new ArrayList<>(uniqueZips.values());
        Collections.sort(sortedZips, (a, b) -> Long.compare(b.modified, a.modified));

        for (BackupSource zip : sortedZips) {
            String label = uniqueLabel(zip.zipName);
            mBackupSources.put(label, zip);
        }
    }

    private void addRootZip(List<BackupSource> zips, File file) {
        if (file.isFile() && isZip(file.getName())) {
            zips.add(new BackupSource(file.getName(), file, null, true, file.lastModified(),
                    "root:" + file.getName()));
        }
    }

    private List<BackupSource> queryDocumentBackups() {
        List<BackupSource> result = new ArrayList<>();
        String folder = BackupAndRestoreHelper.BACKUP_FOLDER_NAME;
        Uri collection = MediaStore.Files.getContentUri("external");
        String[] columns = {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_MODIFIED
        };

        String basePath = Environment.DIRECTORY_DOCUMENTS + "/" + folder;
        String selection = MediaStore.MediaColumns.RELATIVE_PATH + " IN (?, ?)";
        String[] selectionArgs = { basePath + "/", basePath };

        try (Cursor cursor = mContext.getContentResolver().query(
                collection, columns, selection, selectionArgs, null)) {
            if (cursor == null) {
                return result;
            }
            int idIndex = cursor.getColumnIndex(MediaStore.MediaColumns._ID);
            int nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            int dateIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
            while (cursor.moveToNext()) {
                String name = nameIndex >= 0 ? cursor.getString(nameIndex) : null;
                if (!isZip(name) || idIndex < 0) {
                    continue;
                }
                long id = cursor.getLong(idIndex);
                long modified = dateIndex >= 0 ? cursor.getLong(dateIndex) * 1000 : 0;
                Uri uri = ContentUris.withAppendedId(collection, id);
                result.add(new BackupSource(name, null, uri, true, modified,
                        "doc:" + folder + "/" + name));
            }
        } catch (Exception e) {
            Log.d(TAG, "MediaStore backup query failed for %s: %s", folder, e.getMessage());
        }

        return result;
    }

    private List<BackupSource> scanDocumentBackupFolders() {
        List<BackupSource> result = new ArrayList<>();
        File documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
        if (documents == null) {
            return result;
        }

        String folder = BackupAndRestoreHelper.BACKUP_FOLDER_NAME;
        File dir = new File(documents, folder);
        File[] files;
        try {
            files = dir.listFiles();
        } catch (SecurityException e) {
            files = null;
        }
        if (files == null) {
            return result;
        }
        for (File file : files) {
            if (file.isFile() && isZip(file.getName())) {
                result.add(new BackupSource(file.getName(), file, null, true, file.lastModified(),
                        "doc:" + folder + "/" + file.getName()));
            }
        }

        return result;
    }

    private String uniqueLabel(String base) {
        if (!mBackupSources.containsKey(base)) {
            return base;
        }

        String label = base + " (backup)";
        int number = 2;
        while (mBackupSources.containsKey(label)) {
            label = base + " (backup " + number++ + ")";
        }
        return label;
    }

    private static boolean isZip(String name) {
        return name != null && name.toLowerCase(Locale.US).endsWith(".zip");
    }

    private static String canonicalPath(File file) {
        try {
            return file.getCanonicalPath();
        } catch (Exception e) {
            return file.getAbsolutePath();
        }
    }

    private List<File> getBackupDirs() {
        initBackupDirs();

        return mBackupDirs;
    }

    private boolean hasStoragePermissions(Context context) {
        return hasAccessOnlyToAppFolders() || PermissionHelpers.hasStoragePermissions(context);
    }

    public boolean hasBackup() {
        refreshBackupSources();
        return !mBackupSources.isEmpty();
    }

    // Android 11+: only backup through the file manager (no shared dir)
    private boolean hasAccessOnlyToAppFolders() {
        return AppInfoHelpers.getRealSdkVersion(mContext) > 29 || mForceApi30;
    }

    private void saveDataToZip() {
        File mediaDir = getExternalStorageDirectory();
        File dataDir = new File(mediaDir, "data");
        if (dataDir.exists()) {
            File zipFile = new File(mediaDir, LOCAL_BACKUP_ZIP_NAME);
            ZipHelper2.zipDirectory(dataDir, zipFile);
        }
    }
}
