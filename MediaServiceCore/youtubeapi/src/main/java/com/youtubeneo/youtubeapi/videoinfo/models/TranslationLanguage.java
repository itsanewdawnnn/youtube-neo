package com.youtubeneo.youtubeapi.videoinfo.models;

import com.youtubeneo.googlecommon.common.converters.jsonpath.JsonPath;
import com.youtubeneo.googlecommon.common.models.V2.TextItem;

public class TranslationLanguage {
    @JsonPath("$.languageCode")
    private String mLanguageCode;

    @JsonPath("$.languageName")
    private TextItem mLanguageName;

    public String getLanguageCode() {
        return mLanguageCode;
    }

    public String getLanguageName() {
        return mLanguageName != null ? mLanguageName.toString() : null;
    }
}
