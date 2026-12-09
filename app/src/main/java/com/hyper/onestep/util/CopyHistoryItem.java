package com.hyper.onestep.util;

import android.net.Uri;

import java.util.Objects;

public class CopyHistoryItem {
    public final String mContent;
    public final long mTimeStamp;
    public final Uri uri;
    public final String mimeType;
    public final String fileName;

    public CopyHistoryItem(String content, long timeStamp) {
        this(content, null, null, null, timeStamp);
    }

    public CopyHistoryItem(Uri uri, String mimeType, long timeStamp) {
        this(uri, mimeType, null, timeStamp);
    }

    public CopyHistoryItem(Uri uri, String mimeType, String fileName, long timeStamp) {
        this(null, uri, mimeType, fileName, timeStamp);
    }

    private CopyHistoryItem(String content, Uri uri, String mimeType, String fileName, long timeStamp) {
        mContent = content;
        this.uri = uri;
        this.mimeType = mimeType;
        this.fileName = fileName;
        mTimeStamp = timeStamp;
    }

    public boolean isImage() {
        return uri != null && mimeType.startsWith("image/");
    }

    boolean sameContent(CopyHistoryItem other) {
        return other != null && Objects.equals(mContent, other.mContent)
                && Objects.equals(uri, other.uri);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CopyHistoryItem)) return false;
        CopyHistoryItem other = (CopyHistoryItem) o;
        return mTimeStamp == other.mTimeStamp && sameContent(other);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mContent, uri, mTimeStamp);
    }
}
