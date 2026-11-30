package com.leaf.hyperdragshare.codex;

import android.content.Context;
import android.content.res.Resources;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

import com.leaf.hyperdragshare.codex.BoomChipPage.BoomChip;

public class SwipeSelectView extends LinearLayout {

    private final long AUTO_SCROLL_DELAY = 25;
    private int mSelStart;
    private int mSelEnd;
    private int mStartBound;
    private int mEndBound;
    private int mLastTouchIndex;
    private int mStartIndex;
    private boolean mIsSelected;
    private BoomChipPage mBoomPage;
    private boolean mDragStarted;
    private int mDragPointerId = -1;
    private boolean mDeferInitialSelectionVisual;
    private boolean mVisualSelectionApplied;
    private int mAutoScrollTopInset;
    private int mAutoScrollBottomInset;
    private int mAutoScrollVelocity;
    private float mDownRawX;
    private float mDownRawY;
    private BoomChip mDownChip;

    private String mDragText;
    
    
    private final Runnable mStartDrag = new Runnable() {
        @Override
        public void run() {
            if (mDragStarted || mBoomPage == null || TextUtils.isEmpty(mDragText)) {
                return;
            }
            mDragStarted = SystemHyperDragService.startPanelTextDrag(
                    mDragText, mDownRawX, mDownRawY, DragShareSuppression::end);
            if (!mDragStarted) return;
            android.app.Activity activity = mBoomPage.mActivity;
            if (activity instanceof TextSegmentationActivity) {
                ((TextSegmentationActivity) activity).requestAnimatedDismissFromLegacy();
            } else if (activity != null && !activity.isFinishing()) {
                activity.finish();
            }
        }
    };

    private Runnable mAutoScroll = new Runnable() {
        @Override
        public void run() {
            if (mAutoScrollVelocity != 0) {
                mBoomPage.mScroller.scrollBy(0, mAutoScrollVelocity);
                postDelayed(mAutoScroll, AUTO_SCROLL_DELAY);
            }
        }
    };

    public SwipeSelectView(Context context) {
        this(context, null);
    }

    public SwipeSelectView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setBoomPage(BoomChipPage boomPage) {
        mBoomPage = boomPage;
        mAutoScrollVelocity = 0;
        final Resources res = getResources();
        mAutoScrollTopInset = res.getDimensionPixelSize(com.hyper.onestep.R.dimen.auto_scroll_top);
        mAutoScrollBottomInset = res.getDimensionPixelSize(com.hyper.onestep.R.dimen.auto_scroll_bottom);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) mDragPointerId = ev.getPointerId(0);
        if (mDragPointerId == -1) return super.onTouchEvent(ev);
        int pointer = ev.findPointerIndex(mDragPointerId);
        if (pointer < 0) action = MotionEvent.ACTION_CANCEL;
        if (action == MotionEvent.ACTION_POINTER_DOWN) return mSelStart != -1;
        if (action == MotionEvent.ACTION_POINTER_UP) {
            if (ev.getActionIndex() != pointer) return mSelStart != -1;
            action = (ev.getFlags() & MotionEvent.FLAG_CANCELED) != 0
                    ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP;
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mDragStarted = false;
                mDragText = null;
                DragShareSuppression.begin();
                mDownRawX = ev.getRawX(pointer);
                mDownRawY = ev.getRawY(pointer);
                mDeferInitialSelectionVisual = isAtScrollEdge();
                mVisualSelectionApplied = false;
                BoomChip touchedChip = findChip(ev.getX(pointer), ev.getY(pointer), false);
                mDownChip = touchedChip;
                if (touchedChip != null) {
                    initSelection(touchedChip.index);
                    mIsSelected = !touchedChip.word.isSelected();
                    applyInitialSelectionVisual(touchedChip);
                } else {
                    initSelection(-1);
                }
                mAutoScrollVelocity = 0;
                break;
            case MotionEvent.ACTION_MOVE:
                if (mLastTouchIndex != -1) {
                    scrollIfNeeded((int) ev.getRawY(pointer));
                    touchedChip = findChip(ev.getX(pointer), ev.getY(pointer), mSelEnd > mSelStart);
                    if (touchedChip != null && touchedChip.index != mLastTouchIndex) {
                        mVisualSelectionApplied = true;
                        requestDisallowInterceptTouchEvent(true);
                        removeCallbacks(mStartDrag);
                        mLastTouchIndex = touchedChip.index;
                        mStartBound = Math.min(mStartBound, touchedChip.index);
                        mEndBound = Math.max(mEndBound, touchedChip.index);
                        mSelStart = Math.min(mStartIndex, touchedChip.index);
                        mSelEnd = Math.max(mStartIndex, touchedChip.index);
                        performSelect(mIsSelected);
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
                mDragPointerId = -1;
                removeCallbacks(mStartDrag);
                requestDisallowInterceptTouchEvent(false);
                if (!mDragStarted) {
                    DragShareSuppression.end();
                }
                if (mSelStart != -1) {
                    if (mSelStart == mSelEnd) {
                        performSelect(mIsSelected);
                    }
                    if (mIsSelected) {
                        mBoomPage.mBoomActionHandler.onSelect(mSelStart, mSelEnd);
                        if (mStartBound < mSelStart) {
                            mBoomPage.mBoomActionHandler.deSelect(mStartBound, mSelStart - 1);
                        }
                        if (mSelEnd < mEndBound) {
                            mBoomPage.mBoomActionHandler.deSelect(mSelEnd + 1, mEndBound);
                        }
                    } else {
                        if (mStartBound < mSelStart) {
                            mBoomPage.mBoomActionHandler.onSelect(mStartBound, mSelStart - 1);
                        }
                        if (mSelEnd < mEndBound) {
                            mBoomPage.mBoomActionHandler.onSelect(mSelEnd + 1, mEndBound);
                        }
                        mBoomPage.mBoomActionHandler.deSelect(mSelStart, mSelEnd);
                    }
                }
                mAutoScrollVelocity = 0;
                mDeferInitialSelectionVisual = false;
                mVisualSelectionApplied = false;
                break;
            case MotionEvent.ACTION_CANCEL:
                mDragPointerId = -1;
                removeCallbacks(mStartDrag);
                requestDisallowInterceptTouchEvent(false);
                if (!mDragStarted) {
                    DragShareSuppression.end();
                }
                if (mVisualSelectionApplied && mSelStart != -1 && mSelStart == mSelEnd) {
                    if (!mDragStarted || !mBoomPage.mBoomActionHandler.hasSelection()) {
                        performSelect(!mIsSelected);
                    }
                }
                mDragStarted = false;
                mAutoScrollVelocity = 0;
                mDeferInitialSelectionVisual = false;
                mVisualSelectionApplied = false;
                break;
            default:
                removeCallbacks(mStartDrag);
                if (!mDragStarted) {
                    DragShareSuppression.end();
                }
                mAutoScrollVelocity = 0;
                break;
        }
        return mSelStart != -1 ? true : super.onTouchEvent(ev);
    }

    private void scrollIfNeeded(int screenY) {
        final int[] scrollerLocation = new int[2];
        mBoomPage.mScroller.getLocationOnScreen(scrollerLocation);
        final int scrollerTop = scrollerLocation[1];
        final int scrollerBottom = scrollerTop + mBoomPage.mScroller.getHeight();
        final int autoScrollTop = Math.min(
                scrollerTop + mAutoScrollTopInset,
                scrollerTop + mBoomPage.mScroller.getHeight() / 2
        );
        final int autoScrollBottom = Math.max(
                scrollerBottom - mAutoScrollBottomInset,
                scrollerTop + mBoomPage.mScroller.getHeight() / 2
        );
        if (screenY < autoScrollTop) {
            if (mAutoScrollVelocity >= 0) {
                removeCallbacks(mAutoScroll);
                postDelayed(mAutoScroll, AUTO_SCROLL_DELAY);
            }
            mAutoScrollVelocity = (screenY - autoScrollTop) / 2;
        } else if (screenY > autoScrollBottom) {
            if (mAutoScrollVelocity <= 0) {
                removeCallbacks(mAutoScroll);
                postDelayed(mAutoScroll, AUTO_SCROLL_DELAY);
            }
            mAutoScrollVelocity = (screenY - autoScrollBottom) / 2;
        } else {
            mAutoScrollVelocity = 0;
        }
    }

    private void initSelection(int value) {
        mStartBound = value;
        mEndBound = value;
        mSelStart = value;
        mSelEnd = value;
        mStartIndex = value;
        mLastTouchIndex = value;
    }

    private void applyInitialSelectionVisual(BoomChip touchedChip) {
        
        
        
        if (mBoomPage.mBoomActionHandler.hasSelection()) {
            mDragText = mBoomPage.mBoomActionHandler.getSelectedText();
        } else if (touchedChip != null) {
            mDragText = touchedChip.word.getText().toString();
        } else {
            mDragText = mBoomPage.getOriginalText();
        }
        if (!TextUtils.isEmpty(mDragText)) {
            postDelayed(mStartDrag, ViewConfiguration.getLongPressTimeout());
        }
        if (mDeferInitialSelectionVisual) {
            return;
        }
        mVisualSelectionApplied = true;
        if (mIsSelected) {
            touchedChip.setSelected(true);
        }
    }

    private boolean isAtScrollEdge() {
        return !mBoomPage.mScroller.canScrollVertically(-1) || !mBoomPage.mScroller.canScrollVertically(1);
    }

    private void performSelect(boolean isSelected) {
        int startRow = mBoomPage.mLayout.getRowForIndex(mStartBound);
        int endRow = mBoomPage.mLayout.getRowForIndex(mEndBound);
        for (int i = startRow; i <= endRow; ++i) {
            final LinearLayout row = getChipRow(i);
            if (row == null) {
                continue;
            }
            for (int j = 0; j < row.getChildCount(); ++j) {
                View child = row.getChildAt(j);
                if (child.getTag() instanceof BoomChip) {
                    BoomChip chip = (BoomChip) child.getTag();
                    final int index = chip.index;
                    if (index < mStartBound) continue;
                    if (index > mEndBound) return;
                    if (index >= mSelStart && index <= mSelEnd) {
                        chip.setSelected(isSelected);
                    } else {
                        chip.setSelected(!isSelected);
                    }
                }
            }
        }
    }

    private boolean isPointInsideView(float x, float y, View view) {
        final Rect hitRect = new Rect();
        view.getHitRect(hitRect);
        return hitRect.contains((int) x, (int) y);
    }

    private BoomChip findChip(float x, float y, boolean isSwiping) {
        for (int i = 0; i < getChildCount(); ++i) {
            final LinearLayout row = getChipRow(i);
            if (row == null) {
                continue;
            }
            if (isPointInsideView(x, y, row)) {
                final float offsetX = row.getScrollX() - row.getLeft();
                final float offsetY = row.getScrollY() - row.getTop();
                float newX = x + offsetX;
                float newY = y + offsetY - row.getTranslationY();
                for (int j = row.getChildCount() - 1; j >= 0; --j) {
                    View child = row.getChildAt(j);
                    if (isSwiping && newX > child.getX()) {
                        if (child.getTag() instanceof BoomChip) {
                            BoomChip chip = (BoomChip) child.getTag();
                            return chip;
                        }
                        return null;
                    }
                    if (isPointInsideView(newX, newY, child)) {
                        if (child.getTag() instanceof BoomChip) {
                            BoomChip chip = (BoomChip) child.getTag();
                            return chip;
                        }
                        return null;
                    }
                }
                return null;
            }
        }
        return null;
    }

    private LinearLayout getChipRow(int index) {
        final View child = getChildAt(index);
        return child instanceof LinearLayout ? (LinearLayout) child : null;
    }
}
