package com.hyper.onestep.util;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.provider.OpenableColumns;
import android.util.Size;
import android.text.TextUtils;
import android.webkit.MimeTypeMap;
import androidx.core.content.FileProvider;
import com.hyper.onestep.SidebarController;
import com.hyper.onestep.lsp.LSPLogger;
import org.json.JSONArray;
import org.json.JSONObject;

public class RecentClipManager extends DataManager implements IClear {
    private static final String PREFS_NAME = "onestep_clipboard_history";
    private static final String PREFS_KEY_HISTORY = "history";
    private static final String JSON_KEY_CONTENT = "content";
    private static final String JSON_KEY_TIME = "time";
    private static final String JSON_KEY_IMAGE = "image";
    private static final String JSON_KEY_URI = "uri";
    private static final String JSON_KEY_NAME = "name";
    private static final String JSON_KEY_MIME = "mime";
    private static final String ATTACHMENT_DIRECTORY = "clipboard-images";
    private static final int MAX_IMAGE_BYTES = 32 * 1024 * 1024;
    private static final int MAX_FILE_BYTES = 128 * 1024 * 1024;
    private static final int MAX_HISTORY_SIZE = 50;
    
    
    private static final long HISTORY_TTL_MS = 7L * 24L * 60L * 60L * 1000L;
    private volatile static RecentClipManager sInstance;
    public synchronized static RecentClipManager getInstance(Context context) {
        if (sInstance == null) {
            synchronized (RecentClipManager.class) {
                if (sInstance == null) {
                    sInstance = new RecentClipManager(context);
                }
            }
        }
        return sInstance;
    }
    private final Context mContext;
    private final ClipboardManager mClipboard;
    private final SharedPreferences mPreferences;
    private final List<CopyHistoryItem> mHistory = new ArrayList<CopyHistoryItem>();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final HandlerThread mStoreThread;
    private final Handler mStoreHandler;
    private final File mAttachmentDirectory;
    private Uri mLastImageSource;
    private long mLastImageTimestamp;
    private long mAttachmentGeneration;
    private RecentClipManager(Context context) {
        mContext = resolveOperationContext(context);
        mClipboard = mContext == null ? null
                : (ClipboardManager) mContext.getSystemService(Context.CLIPBOARD_SERVICE);
        mAttachmentDirectory = mContext == null ? null : new File(mContext.getFilesDir(), ATTACHMENT_DIRECTORY);
        SharedPreferences preferences = null;
        if (mContext != null) {
            try {
                preferences = openPreferences(mContext);
            } catch (Throwable t) {
                LSPLogger.e("RecentClipManager: open history preferences failed", t);
            }
        }
        mPreferences = preferences;
        mStoreThread = new HandlerThread(
                RecentClipManager.class.getName() + ".Store",
                Process.THREAD_PRIORITY_BACKGROUND);
        mStoreThread.start();
        mStoreHandler = new Handler(mStoreThread.getLooper());
        restoreHistory();
        mStoreHandler.post(this::removeOrphanedAttachments);
        recordPrimaryClip(false);
        registerPrimaryClipListener();
    }
    private static SharedPreferences openPreferences(Context context) {
        Context storageContext = context;
        if (!context.isDeviceProtectedStorage()) {
            Context deviceContext = context.createDeviceProtectedStorageContext();
            if (deviceContext != null) {
                storageContext = deviceContext;
            }
        }
        return storageContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
    private static Context resolveOperationContext(Context fallback) {
        try {
            SidebarController controller = SidebarController.peekInstance();
            if (controller != null && controller.getHostContext() != null) {
                Context hostContext = controller.getHostContext();
                Context applicationContext = hostContext.getApplicationContext();
                LSPLogger.i("RecentClipManager: using SystemUI host context");
                return applicationContext == null ? hostContext : applicationContext;
            }
        } catch (Throwable t) {
            LSPLogger.e("RecentClipManager: resolve SystemUI host context failed", t);
        }
        if (fallback == null) {
            LSPLogger.e("RecentClipManager: no operation context available");
            return null;
        }
        Context applicationContext = fallback.getApplicationContext();
        LSPLogger.w("RecentClipManager: SystemUI host context unavailable; using fallback");
        return applicationContext == null ? fallback : applicationContext;
    }
    private void registerPrimaryClipListener() {
        if (mClipboard == null) {
            LSPLogger.w("RecentClipManager: ClipboardManager unavailable");
            return;
        }
        try {
            mClipboard.addPrimaryClipChangedListener(
                    new ClipboardManager.OnPrimaryClipChangedListener() {
                @Override
                public void onPrimaryClipChanged() {
                    LSPLogger.d("RecentClipManager: primary clip changed");
                    try {
                        mListener.onCopyHistoryChanged();
                    } catch (Throwable t) {
                        LSPLogger.e("RecentClipManager: history callback failed", t);
                    }
                }
            });
            LSPLogger.i("RecentClipManager: registered primary clip listener");
        } catch (Throwable t) {
            LSPLogger.e("RecentClipManager: register primary clip listener failed", t);
        }
    }
    public List<CopyHistoryItem> getCopyList() {
        pruneExpiredHistory();
        synchronized (mHistory) {
            return new ArrayList<>(mHistory);
        }
    }
    public boolean remove(CopyHistoryItem item) {
        if (item == null) return false;
        synchronized (mHistory) {
            if (!mHistory.remove(item)) return false;
            persistHistoryLocked();
            deleteAttachment(item);
        }
        if (item.sameContent(getPrimaryItem())) {
            clearSystemPrimaryClip("remove");
        }
        notifyListenersOnMainThread();
        return true;
    }
    private void recordPrimaryClip(boolean updateTimestamp) {
        CopyHistoryItem item = getPrimaryItem();
        if (item == null) return;
        if (item.isImage()) {
            recordImage(item, updateTimestamp);
            return;
        }
        recordItem(item, updateTimestamp);
    }

    private void recordItem(CopyHistoryItem item, boolean updateTimestamp) {
        synchronized (mHistory) {
            long timestamp = item.mTimeStamp;
            for (int i = mHistory.size() - 1; i >= 0; i--) {
                CopyHistoryItem previous = mHistory.get(i);
                if (item.sameContent(previous)) {
                    if (!updateTimestamp) timestamp = previous.mTimeStamp;
                    mHistory.remove(i);
                }
            }
            CopyHistoryItem entry = item.uri != null
                    ? new CopyHistoryItem(item.uri, item.mimeType, item.fileName, timestamp)
                    : new CopyHistoryItem(item.mContent, timestamp);
            int index = 0;
            while (index < mHistory.size() && mHistory.get(index).mTimeStamp > timestamp) {
                index++;
            }
            mHistory.add(index, entry);
            if (mHistory.size() > MAX_HISTORY_SIZE) {
                deleteAttachment(mHistory.remove(mHistory.size() - 1));
            }
            persistHistoryLocked();
        }
    }

    private CopyHistoryItem getPrimaryItem() {
        if (mClipboard == null) {
            return null;
        }
        try {
            ClipData clipData = mClipboard.getPrimaryClip();
            if (clipData == null || clipData.getItemCount() == 0) {
                return null;
            }
            ClipData.Item item = clipData.getItemAt(0);
            ClipDescription description = clipData.getDescription();
            String[] imageTypes = description.filterMimeTypes("image/*");
            Uri uri = item.getUri();
            boolean image = imageTypes != null && imageTypes.length > 0;
            boolean stationAttachment = attachmentFile(uri) != null && description.getMimeTypeCount() > 0;
            if ((image || stationAttachment) && uri != null && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
                if (description.getExtras() != null
                        && description.getExtras().getBoolean("android.content.extra.IS_SENSITIVE")) {
                    return null;
                }
                long timestamp = description.getTimestamp();
                String mimeType = image ? imageTypes[0] : description.getMimeType(0);
                CharSequence label = stationAttachment ? description.getLabel() : null;
                return new CopyHistoryItem(uri, mimeType, label == null ? null : label.toString(),
                        timestamp > 0L ? timestamp : System.currentTimeMillis());
            }
            CharSequence text = item.getText();
            return TextUtils.isEmpty(text) ? null
                    : new CopyHistoryItem(text.toString(), System.currentTimeMillis());
        } catch (Throwable t) {
            LSPLogger.e("RecentClipManager: read primary clip failed", t);
            return null;
        }
    }

    public void copyImage(Uri uri, String mimeType) {
        copyAttachment(new CopyHistoryItem(uri, mimeType, System.currentTimeMillis()));
    }

    public void copyAttachment(CopyHistoryItem item) {
        if (mClipboard == null) throw new IllegalStateException("Clipboard is unavailable");
        File stored = attachmentFile(item.uri);
        if (stored != null && !stored.isFile()) throw new IllegalStateException("Clipboard attachment is unavailable");
        mClipboard.setPrimaryClip(new ClipData(item.fileName == null ? "workspace" : item.fileName,
                new String[]{item.mimeType}, new ClipData.Item(item.uri)));
        // Android can limit clipboard reads when the app in a slot has focus.
        CopyHistoryItem copied = new CopyHistoryItem(item.uri, item.mimeType, item.fileName, System.currentTimeMillis());
        if (stored == null) recordImage(copied, true);
        else recordItem(copied, true);
        notifyListenersOnMainThread();
    }

    public void storeTransferredText(String text) {
        recordItem(new CopyHistoryItem(text, System.currentTimeMillis()), true);
        notifyListenersOnMainThread();
    }

    public void storeTransferredAttachment(Uri uri, String advertisedMime, Consumer<Boolean> onStored) {
        long time = System.currentTimeMillis();
        final long generation;
        synchronized (mHistory) {
            generation = mAttachmentGeneration;
        }
        mStoreHandler.post(() -> {
            String mimeType = transferredMime(uri, advertisedMime);
            String fileName = displayName(uri);
            boolean stored = storeAttachment(new CopyHistoryItem(uri, mimeType, fileName, time), generation);
            mMainHandler.post(() -> onStored.accept(stored));
        });
    }

    private String transferredMime(Uri uri, String advertisedMime) {
        try {
            String resolved = mContext.getContentResolver().getType(uri);
            if (!TextUtils.isEmpty(resolved) && !"application/octet-stream".equals(resolved)) return resolved;
        } catch (RuntimeException ignored) {
            // Some sources grant the stream without exposing its metadata.
        }
        return TextUtils.isEmpty(advertisedMime) || advertisedMime.contains("*")
                ? "application/octet-stream" : advertisedMime;
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = mContext.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
            return column < 0 ? null : cursor.getString(column);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private void recordImage(CopyHistoryItem item, boolean updateTimestamp) {
        File stored = attachmentFile(item.uri);
        if (stored != null) {
            if (stored.isFile()) recordItem(item, updateTimestamp);
            return;
        }
        final long generation;
        synchronized (mHistory) {
            if (item.uri.equals(mLastImageSource)
                    && Math.abs(item.mTimeStamp - mLastImageTimestamp) < 1000L) return;
            mLastImageSource = item.uri;
            mLastImageTimestamp = item.mTimeStamp;
            generation = mAttachmentGeneration;
        }
        mStoreHandler.post(() -> storeAttachment(item, generation));
    }

    private boolean storeAttachment(CopyHistoryItem item, long generation) {
        File existing = attachmentFile(item.uri);
        if (existing != null) {
            synchronized (mHistory) {
                if (generation != mAttachmentGeneration || !existing.isFile()) return false;
                recordItem(item, true);
            }
            notifyListenersOnMainThread();
            return true;
        }
        File file = null;
        try {
            if (!mAttachmentDirectory.isDirectory() && !mAttachmentDirectory.mkdirs()) {
                throw new IOException("Cannot create attachment directory");
            }
            String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(item.mimeType);
            file = File.createTempFile("clip-", extension == null ? ".bin" : "." + extension,
                    mAttachmentDirectory);
            try (InputStream input = mContext.getContentResolver().openInputStream(item.uri);
                 FileOutputStream output = new FileOutputStream(file)) {
                if (input == null) throw new IOException("Attachment is unavailable");
                byte[] buffer = new byte[64 * 1024];
                int limit = item.isImage() ? MAX_IMAGE_BYTES : MAX_FILE_BYTES;
                int total = 0;
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > limit) throw new IOException("Attachment is too large");
                    output.write(buffer, 0, read);
                }
                if (total == 0 && item.isImage()) throw new IOException("Clipboard image is empty");
            }
            String name = TextUtils.isEmpty(item.fileName) ? file.getName() : item.fileName;
            Uri uri = FileProvider.getUriForFile(mContext, mContext.getPackageName() + ".drag-files", file, name);
            synchronized (mHistory) {
                if (generation != mAttachmentGeneration) return false;
                recordItem(new CopyHistoryItem(uri, item.mimeType, name, item.mTimeStamp), true);
            }
            file = null;
            notifyListenersOnMainThread();
            return true;
        } catch (IOException | RuntimeException error) {
            LSPLogger.w("RecentClipManager: attachment unavailable (" + error.getClass().getSimpleName() + ")");
            synchronized (mHistory) {
                if (item.uri.equals(mLastImageSource) && item.mTimeStamp == mLastImageTimestamp) {
                    mLastImageSource = null;
                }
            }
            return false;
        } finally {
            if (file != null) file.delete();
        }
    }

    private File attachmentFile(Uri uri) {
        if (mAttachmentDirectory == null || uri == null
                || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                || !(mContext.getPackageName() + ".drag-files").equals(uri.getAuthority())) return null;
        List<String> path = uri.getPathSegments();
        if (path.size() != 3 || !"internal_files".equals(path.get(0))
                || !ATTACHMENT_DIRECTORY.equals(path.get(1))
                || !path.get(2).matches("clip-[0-9]+\\.[A-Za-z0-9]+")) return null;
        return new File(mAttachmentDirectory, path.get(2));
    }

    private void deleteAttachment(CopyHistoryItem item) {
        File file = attachmentFile(item.uri);
        if (file != null) mStoreHandler.post(file::delete);
    }

    private void removeOrphanedAttachments() {
        if (mAttachmentDirectory == null) return;
        File[] files = mAttachmentDirectory.listFiles();
        if (files == null) return;
        Set<File> retained = new HashSet<>();
        synchronized (mHistory) {
            for (CopyHistoryItem item : mHistory) {
                if (item.uri != null) retained.add(attachmentFile(item.uri));
            }
        }
        for (File file : files) {
            if (file.isFile() && !retained.contains(file)) file.delete();
        }
    }

    public void loadImageThumbnail(CopyHistoryItem item, int size, Consumer<Bitmap> callback) {
        File file = attachmentFile(item.uri);
        if (file == null) return;
        mStoreHandler.post(() -> {
            try {
                Bitmap thumbnail = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file),
                        (decoder, info, source) -> {
                            Size bounds = info.getSize();
                            float scale = Math.min(1f, (float) size
                                    / Math.max(bounds.getWidth(), bounds.getHeight()));
                            decoder.setTargetSize(Math.max(1, Math.round(bounds.getWidth() * scale)),
                                    Math.max(1, Math.round(bounds.getHeight() * scale)));
                        });
                mMainHandler.post(() -> callback.accept(thumbnail));
            } catch (IOException | RuntimeException error) {
                LSPLogger.w("RecentClipManager: unable to load clipboard thumbnail");
            }
        });
    }
    private boolean clearSystemPrimaryClip(String source) {
        if (mClipboard == null) {
            return false;
        }
        try {
            mClipboard.clearPrimaryClip();
            return true;
        } catch (Throwable t) {
            LSPLogger.e("RecentClipManager." + source + ": clear primary clip failed", t);
            return false;
        }
    }
    private void restoreHistory() {
        if (mPreferences == null) {
            return;
        }
        String encoded;
        try {
            encoded = mPreferences.getString(PREFS_KEY_HISTORY, null);
        } catch (Throwable t) {
            LSPLogger.e("RecentClipManager: read history preferences failed", t);
            return;
        }
        if (TextUtils.isEmpty(encoded)) {
            return;
        }
        List<CopyHistoryItem> restored = new ArrayList<CopyHistoryItem>();
        Set<String> seen = new HashSet<String>();
        Set<Uri> seenAttachments = new HashSet<>();
        try {
            JSONArray array = new JSONArray(encoded);
            int count = Math.min(array.length(), MAX_HISTORY_SIZE);
            for (int i = 0; i < count; i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) continue;
                long time = object.optLong(JSON_KEY_TIME, 0L);
                if (time <= 0L) {
                    time = System.currentTimeMillis();
                }
                String attachment = object.optString(JSON_KEY_URI, object.optString(JSON_KEY_IMAGE, ""));
                if (!attachment.isEmpty()) {
                    Uri uri = Uri.parse(attachment);
                    File file = attachmentFile(uri);
                    String mime = object.optString(JSON_KEY_MIME, "");
                    if (file != null && file.isFile() && !mime.isEmpty() && seenAttachments.add(uri)) {
                        restored.add(new CopyHistoryItem(uri, mime, object.optString(JSON_KEY_NAME, null), time));
                    }
                } else {
                    String content = object.optString(JSON_KEY_CONTENT, "");
                    if (!content.isEmpty() && seen.add(content)) {
                        restored.add(new CopyHistoryItem(content, time));
                    }
                }
            }
        } catch (Throwable t) {
            LSPLogger.e("RecentClipManager: stored history is invalid ("
                    + t.getClass().getSimpleName() + ")");
            return;
        }
        synchronized (mHistory) {
            mHistory.clear();
            mHistory.addAll(restored);
        }
        LSPLogger.i("RecentClipManager: restored history count=" + restored.size());
        pruneExpiredHistory();
    }

    private void pruneExpiredHistory() {
        long cutoff = System.currentTimeMillis() - HISTORY_TTL_MS;
        boolean changed = false;
        synchronized (mHistory) {
            for (int i = mHistory.size() - 1; i >= 0; i--) {
                if (mHistory.get(i).mTimeStamp > 0L
                        && mHistory.get(i).mTimeStamp < cutoff) {
                    deleteAttachment(mHistory.remove(i));
                    changed = true;
                }
            }
            if (changed) {
                persistHistoryLocked();
                LSPLogger.i("RecentClipManager: pruned expired history, remain="
                        + mHistory.size());
            }
        }
    }
    private void persistHistoryLocked() {
        if (mPreferences == null) {
            return;
        }
        final String encoded;
        try {
            JSONArray array = new JSONArray();
            for (CopyHistoryItem item : mHistory) {
                JSONObject object = new JSONObject();
                if (item.uri != null) {
                    object.put(item.isImage() ? JSON_KEY_IMAGE : JSON_KEY_URI, item.uri.toString());
                    object.put(JSON_KEY_MIME, item.mimeType);
                    object.put(JSON_KEY_NAME, item.fileName);
                } else {
                    object.put(JSON_KEY_CONTENT, item.mContent);
                }
                object.put(JSON_KEY_TIME, item.mTimeStamp);
                array.put(object);
            }
            encoded = array.toString();
        } catch (Throwable t) {
            LSPLogger.e("RecentClipManager: encode history failed ("
                    + t.getClass().getSimpleName() + ")");
            return;
        }
        mStoreHandler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean committed = mPreferences.edit()
                            .putString(PREFS_KEY_HISTORY, encoded)
                            .commit();
                    if (!committed) {
                        LSPLogger.e("RecentClipManager: persist history commit failed");
                    }
                } catch (Throwable t) {
                    LSPLogger.e("RecentClipManager: persist history failed", t);
                }
            }
        });
    }
    private void notifyListenersOnMainThread() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            notifyListener();
        } else {
            mMainHandler.post(new Runnable() {
                @Override
                public void run() {
                    notifyListener();
                }
            });
        }
    }
    @Override
    public void clear() {
        synchronized (mHistory) {
            mAttachmentGeneration++;
            mLastImageSource = null;
            for (CopyHistoryItem item : mHistory) deleteAttachment(item);
            mHistory.clear();
            persistHistoryLocked();
        }
        clearSystemPrimaryClip("clear");
        notifyListenersOnMainThread();
    }

    public interface CopyHistoryListener {
        void onCopyHistoryChanged();
    }

    private final CopyHistoryListener mListener = new CopyHistoryListener() {
        @Override
        public void onCopyHistoryChanged() {
            recordPrimaryClip(true);
            notifyListenersOnMainThread();
        }
    };
    public void refresh() {
        recordPrimaryClip(false);
        notifyListenersOnMainThread();
    }
}
