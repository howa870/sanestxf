/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.managers;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;

import venista.app.R;

public class AttributeManager {
    public static int ifl_attr_ui_titleText = 0;
    public static int ifl_attr_ui_subtitleText = 1;
    public static int ifl_attr_ui_iconRes = 2;
    public static int ifl_attr_ui_spaceBottom = 3;
    public static int ifl_attr_ui_spaceTop = 4;
    public static int ifl_attr_ui_enableSubIcon = 5;
    public static int ifl_attr_ui_subIconRes = 6;
    public static int ifl_attr_ui_iconResTint = 7;
    public static int ifl_attr_ui_iconPadding = 8;
    public static int ifl_attr_ui_enableIcon = 9;

    private static final int[] ATTR_IDS = new int[] {
            R.attr.ifl_attr_ui_titleText,
            R.attr.ifl_attr_ui_subtitleText,
            R.attr.ifl_attr_ui_iconRes,
            R.attr.ifl_attr_ui_spaceBottom,
            R.attr.ifl_attr_ui_spaceTop,
            R.attr.ifl_attr_ui_enableSubIcon,
            R.attr.ifl_attr_ui_subIconRes,
            R.attr.ifl_attr_ui_iconResTint,
            R.attr.ifl_attr_ui_iconPadding,
            R.attr.ifl_attr_ui_enableIcon
    };

    private static int[] sortedAttrIds;
    private static int[] logicalToSortedIndex;

    private TypedArray typedArray;
    private boolean recycled = false;

    private static synchronized void ensureAttrTable() {
        if (sortedAttrIds != null) return;
        int n = ATTR_IDS.length;
        int[] sorted = ATTR_IDS.clone();
        java.util.Arrays.sort(sorted);
        int[] map = new int[n];
        for (int i = 0; i < n; i++) {
            map[i] = java.util.Arrays.binarySearch(sorted, ATTR_IDS[i]);
        }
        sortedAttrIds = sorted;
        logicalToSortedIndex = map;
    }

    public AttributeManager(Context ctx, AttributeSet attrs) {
        if (ctx != null && attrs != null) {
            ensureAttrTable();
            this.typedArray = ctx.obtainStyledAttributes(attrs, sortedAttrIds);
        }
    }

    private int resolveIndex(int attrCode) {
        if (typedArray == null || recycled || attrCode < 0 || attrCode >= ATTR_IDS.length) {
            return -1;
        }
        return logicalToSortedIndex[attrCode];
    }

    public void recycleTypedArray() {
        if (typedArray != null && !recycled) {
            typedArray.recycle();
            recycled = true;
            typedArray = null;
        }
    }

    public String getString(int attrId) {
        int idx = resolveIndex(attrId);
        if (idx < 0) return null;
        return typedArray.getString(idx);
    }

    public String getString(int attrId, String def) {
        int idx = resolveIndex(attrId);
        if (idx < 0) return def;
        String value = typedArray.getString(idx);
        return value != null ? value : def;
    }

    public int getInteger(int attrId, int def) {
        int idx = resolveIndex(attrId);
        if (idx < 0) return def;
        return typedArray.getInteger(idx, def);
    }

    public boolean getBoolean(int attrId, boolean def) {
        int idx = resolveIndex(attrId);
        if (idx < 0) return def;
        return typedArray.getBoolean(idx, def);
    }

    public int getResourceId(int attrId, int def) {
        int idx = resolveIndex(attrId);
        if (idx < 0) return def;
        return typedArray.getResourceId(idx, def);
    }
}
