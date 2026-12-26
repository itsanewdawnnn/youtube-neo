package com.youtubeneo.app.mobile.ui.browse;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.app.common.app.models.data.BrowseSection;
import com.youtubeneo.app.tv.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Drawer list of {@link BrowseSection}s (Home, Subscriptions, History, ...).
 */
class SectionAdapter extends RecyclerView.Adapter<SectionAdapter.ViewHolder> {
    /**
     * Sections that live behind the bottom navigation / You tab. They stay in the adapter so
     * presenter section indexes remain aligned, but are not shown as Home category chips.
     */
    private static final int[] HIDDEN_CHIP_IDS = {
            MediaGroup.TYPE_CHANNEL_UPLOADS,
            MediaGroup.TYPE_SUBSCRIPTIONS,
            MediaGroup.TYPE_HISTORY,
            MediaGroup.TYPE_USER_PLAYLISTS,
            MediaGroup.TYPE_MY_VIDEOS,
            MediaGroup.TYPE_NOTIFICATIONS
    };

    interface OnSectionAction {
        void onSection(BrowseSection section);
    }

    private final OnSectionAction mClick;
    private final List<BrowseSection> mSections = new ArrayList<>();
    private int mSelectedId = -1;

    SectionAdapter(OnSectionAction click) {
        mClick = click;
    }

    void add(int index, BrowseSection section) {
        for (int i = 0; i < mSections.size(); i++) {
            if (mSections.get(i).getId() == section.getId()) {
                mSections.remove(i);
                break;
            }
        }
        if (index < 0 || index > mSections.size()) {
            mSections.add(section);
        } else {
            mSections.add(index, section);
        }
        notifyDataSetChanged();
    }

    void remove(BrowseSection section) {
        if (section == null) {
            return;
        }
        for (int i = 0; i < mSections.size(); i++) {
            if (mSections.get(i).getId() == section.getId()) {
                mSections.remove(i);
                notifyDataSetChanged();
                return;
            }
        }
    }

    void clear() {
        mSections.clear();
        notifyDataSetChanged();
    }

    BrowseSection getItem(int index) {
        return mSections.get(index);
    }

    int indexOf(BrowseSection section) {
        if (section == null) {
            return -1;
        }
        return indexOfId(section.getId());
    }

    int indexOfId(int sectionId) {
        for (int i = 0; i < mSections.size(); i++) {
            if (mSections.get(i).getId() == sectionId) {
                return i;
            }
        }
        return -1;
    }

    void setSelected(BrowseSection section) {
        mSelectedId = section != null ? section.getId() : -1;
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return mSections.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.mobile_section_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        BrowseSection section = mSections.get(position);
        // Settings is its own screen, not a chip. Library sections are reachable from the You
        // tab and bottom navigation. Keep them in the adapter so presenter section indexes stay
        // aligned, but hide them from the Home chip row. A GONE view alone is still measured by
        // RecyclerView, so its width and margins must be zeroed too; otherwise the row scrolls
        // past the last visible chip and can leave the whole row blank.
        boolean hidden = section.getType() == BrowseSection.TYPE_SETTINGS_GRID
                || isHiddenChip(section.getId());
        applyHiddenLayout(holder, hidden);
        if (hidden) {
            return;
        }

        holder.title.setText(section.getTitle());

        boolean selected = section.getId() == mSelectedId;
        holder.itemView.setBackgroundResource(selected
                ? R.drawable.bg_yn_chip_selected : R.drawable.bg_yn_chip);
        int textColor = ContextCompat.getColor(holder.itemView.getContext(), selected
                ? R.color.yn_chip_selected_text : R.color.mobile_text_primary);
        holder.title.setTextColor(textColor);

        // YouTube-style category chips are text only.
        holder.icon.setVisibility(View.GONE);

        holder.itemView.setOnClickListener(v -> {
            if (mClick != null) {
                mClick.onSection(section);
            }
        });
    }

    private static void applyHiddenLayout(ViewHolder holder, boolean hidden) {
        View itemView = holder.itemView;
        itemView.setVisibility(hidden ? View.GONE : View.VISIBLE);
        ViewGroup.LayoutParams lp = itemView.getLayoutParams();
        if (lp == null) {
            return;
        }
        lp.width = hidden ? 0 : holder.normalWidth;
        lp.height = hidden ? 0 : holder.normalHeight;
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) lp;
            margins.setMarginStart(hidden ? 0 : holder.normalMarginStart);
            margins.setMarginEnd(hidden ? 0 : holder.normalMarginEnd);
        }
        itemView.setLayoutParams(lp);
    }

    static boolean isHiddenChip(int sectionId) {
        for (int id : HIDDEN_CHIP_IDS) {
            if (id == sectionId) {
                return true;
            }
        }
        return false;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView title;
        final int normalWidth;
        final int normalHeight;
        final int normalMarginStart;
        final int normalMarginEnd;

        ViewHolder(View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.section_icon);
            title = itemView.findViewById(R.id.section_title);
            ViewGroup.LayoutParams lp = itemView.getLayoutParams();
            normalWidth = lp != null ? lp.width : ViewGroup.LayoutParams.WRAP_CONTENT;
            normalHeight = lp != null ? lp.height : ViewGroup.LayoutParams.WRAP_CONTENT;
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) lp;
                normalMarginStart = margins.getMarginStart();
                normalMarginEnd = margins.getMarginEnd();
            } else {
                normalMarginStart = 0;
                normalMarginEnd = 0;
            }
        }
    }
}
