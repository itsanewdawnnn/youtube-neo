package com.youtubeneo.youtubeapi.common.models.V2;

import com.youtubeneo.googlecommon.common.converters.jsonpath.JsonPath;
import com.youtubeneo.googlecommon.common.models.V2.TextItem;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.youtubeapi.common.helpers.TileMetadataParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Metadata of a TV tileRenderer (subscription feed, home rows, search V4).
 * Parsing rules live in {@link TileMetadataParser} so both TV browse paths share them.
 */
public class Metadata {
    @JsonPath("$.title")
    private TextItem mTitle;
    @JsonPath("$.lines[0].lineRenderer.items[*].lineItemRenderer.text")
    private List<TextItem> mLine1Text;
    @JsonPath("$.lines[1].lineRenderer.items[*].lineItemRenderer.text")
    private List<TextItem> mLine2Text;
    @JsonPath("$.lines[*].lineRenderer.items[0].lineItemRenderer.badge.metadataBadgeRenderer.style")
    private List<String> mBadgeStyles;
    @JsonPath("$.lines[*].lineRenderer.items[0].lineItemRenderer.badge.metadataBadgeRenderer.label")
    private List<String> mBadgeLabels;

    private boolean mParsed;
    private String mAuthor;
    private String mViewCount;
    private String mPublishedTime;

    public String getTitle() {
        return mTitle != null ? Helpers.toString(mTitle.getText()) : null;
    }

    public String getUserName() {
        parseLines();
        return mAuthor;
    }

    public CharSequence getViewCountText() {
        parseLines();
        return mViewCount;
    }

    public String getPublishedTime() {
        parseLines();
        return mPublishedTime;
    }

    public List<String> getBadgeStyles() {
        return mBadgeStyles;
    }

    public List<String> getBadgeLabels() {
        return mBadgeLabels;
    }

    private synchronized void parseLines() {
        if (mParsed) {
            return;
        }
        mParsed = true;

        TileMetadataParser.Result result = TileMetadataParser.parse(toParts(mLine1Text), toParts(mLine2Text));
        mAuthor = result.getAuthor();
        mViewCount = result.getViewCountText();
        mPublishedTime = result.getPublishedTime();
    }

    private static List<String> toParts(List<TextItem> items) {
        List<String> result = new ArrayList<>();
        if (items != null) {
            for (TextItem item : items) {
                if (item == null) {
                    continue;
                }
                String text = Helpers.toString(item.getText());
                if (text != null) {
                    result.add(text);
                }
            }
        }
        return result;
    }
}
