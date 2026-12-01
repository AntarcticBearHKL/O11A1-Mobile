package com.o11a1.videotest;

/** Reports a page's vertical scroll delta and absolute offset to the player. */
interface ContentScrollListener {
    void onContentScroll(int delta, int position);
}
