package com.hyper.onestep.ui.topbar;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Fits a component's content into the pager while preserving its proportions and touch mapping. */
final class TopComponentFrame extends ViewGroup {
    private final int minDesignWidth;
    private final int designHeight;
    private float contentScale;

    TopComponentFrame(Context context, int minDesignWidth, int designHeight) {
        super(context);
        this.minDesignWidth = minDesignWidth;
        this.designHeight = designHeight;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);

        int contentWidth = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        int contentHeight = Math.max(0, height - getPaddingTop() - getPaddingBottom());
        contentScale = Math.min(contentWidth / (float) minDesignWidth, contentHeight / (float) designHeight);
        int designWidth = contentScale > 0f ? Math.round(contentWidth / contentScale) : 0;
        getChildAt(0).measure(MeasureSpec.makeMeasureSpec(designWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(designHeight, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        View card = getChildAt(0);
        int contentHeight = bottom - top - getPaddingTop() - getPaddingBottom();
        int cardTop = getPaddingTop() + Math.max(0, (contentHeight - Math.round(designHeight * contentScale)) / 2);
        int cardLeft = getPaddingLeft();
        card.layout(cardLeft, cardTop, cardLeft + card.getMeasuredWidth(), cardTop + designHeight);
        card.setPivotX(0f);
        card.setPivotY(0f);
        card.setScaleX(contentScale);
        card.setScaleY(contentScale);
    }
}
