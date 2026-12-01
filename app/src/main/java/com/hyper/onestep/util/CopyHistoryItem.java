package com.hyper.onestep.util;

import android.net.Uri;

import java.util.Objects;

public class CopyHistoryItem {
    public final String mContent;
    public final long mTimeStamp;
    public final Uri imageUri;
    public final String imageMimeType;

    public CopyHistoryItem(String content, long timeStamp) {
        this(content, null, null, timeStamp);
    }

    public CopyHistoryItem(Uri uri, String mimeType, long timeStamp) {
        this(null, uri, mimeType, timeStamp);
    }

    private CopyHistoryItem(String content, Uri uri, String mimeType, long timeStamp) {
        mContent = content;
        imageUri = uri;
        imageMimeType = mimeType;
        mTimeStamp = timeStamp;
    }

    public boolean isImage() {
        return imageUri != null;
    }

    boolean sameContent(CopyHistoryItem other) {
        return other != null && Objects.equals(mContent, other.mContent)
                && Objects.equals(imageUri, other.imageUri);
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
        return Objects.hash(mContent, imageUri, mTimeStamp);
    }
}
