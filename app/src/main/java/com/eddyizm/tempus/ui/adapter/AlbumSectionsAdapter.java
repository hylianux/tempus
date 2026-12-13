package com.eddyizm.tempus.ui.adapter;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.eddyizm.tempus.R;
import com.eddyizm.tempus.databinding.ItemArtistReleaseSectionBinding;
import com.eddyizm.tempus.interfaces.ClickCallback;
import com.eddyizm.tempus.subsonic.models.AlbumID3;
import com.eddyizm.tempus.util.Constants;
import com.eddyizm.tempus.util.ReleaseTypeSections;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AlbumSectionsAdapter extends RecyclerView.Adapter<AlbumSectionsAdapter.ViewHolder> {
    private final android.content.Context context;
    private final ClickCallback click;
    private ItemArtistReleaseSectionBinding view;
    private Map<String, List<AlbumID3>> albumMap;
    private List<String> sectionKeys;
    /** Plural headings for a section of one release type, e.g. "Albums". */
    private final Map<String, String> sectionTitles;
    /** Singular names joined into the heading of a combined section, e.g. "Album • Live". */
    private final Map<String, String> typeNames;

    public AlbumSectionsAdapter(android.content.Context context, ClickCallback click) {
        this.click = click;
        this.context = context;
        this.albumMap = Collections.emptyMap();
        this.sectionKeys = Collections.emptyList();
        this.sectionTitles = Map.of(
                "album", context.getString(R.string.artist_page_title_album_section),
                "ep", context.getString(R.string.artist_page_title_ep_section),
                "single", context.getString(R.string.artist_page_title_single_section),
                "compilation", context.getString(R.string.artist_page_title_compilation_section),
                "soundtrack", context.getString(R.string.artist_page_title_soundtrack_section),
                "live", context.getString(R.string.artist_page_title_live_section),
                "remix", context.getString(R.string.artist_page_title_remix_section)
        );
        this.typeNames = Map.ofEntries(
                Map.entry("album", context.getString(R.string.release_type_album)),
                Map.entry("broadcast", context.getString(R.string.release_type_broadcast)),
                Map.entry("ep", context.getString(R.string.release_type_ep)),
                Map.entry("other", context.getString(R.string.release_type_other)),
                Map.entry("single", context.getString(R.string.release_type_single)),
                Map.entry("audiobook", context.getString(R.string.release_type_audiobook)),
                Map.entry("audio drama", context.getString(R.string.release_type_audio_drama)),
                Map.entry("compilation", context.getString(R.string.release_type_compilation)),
                Map.entry("demo", context.getString(R.string.release_type_demo)),
                Map.entry("dj-mix", context.getString(R.string.release_type_dj_mix)),
                Map.entry("field recording", context.getString(R.string.release_type_field_recording)),
                Map.entry("interview", context.getString(R.string.release_type_interview)),
                Map.entry("live", context.getString(R.string.release_type_live)),
                Map.entry("mixtape/street", context.getString(R.string.release_type_mixtape)),
                Map.entry("remix", context.getString(R.string.release_type_remix)),
                Map.entry("soundtrack", context.getString(R.string.release_type_soundtrack)),
                Map.entry("spokenword", context.getString(R.string.release_type_spoken_word))
        );
        this.view = null;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        this.view = ItemArtistReleaseSectionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(this.view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String typeName = sectionKeys.get(position);
        String sectionTitle = ReleaseTypeSections.title(typeName, sectionTitles::get, typeNames::get);
        holder.item.typeTitle.setText(sectionTitle);
        holder.item.mainAlbumsSeeAllTextView.setTag(typeName);

        List<AlbumID3> albums = albumMap.get(typeName);

        holder.item.mainAlbumsRecyclerView.setLayoutManager(new LinearLayoutManager(this.context, LinearLayoutManager.HORIZONTAL, false));
        holder.item.mainAlbumsRecyclerView.setHasFixedSize(true);
        holder.item.mainAlbumsRecyclerView.setNestedScrollingEnabled(false);

        AlbumCarouselAdapter mainAlbumAdapter = new AlbumCarouselAdapter(this.click, false);
        holder.item.mainAlbumsRecyclerView.setAdapter(mainAlbumAdapter);

        if (holder.item != null && albums != null) {
            holder.item.mainAlbumsSeeAllTextView.setVisibility(albums.size() > 5 ? View.VISIBLE : View.GONE);
            mainAlbumAdapter.setItems(albums);
        }
    }

    @Override
    public int getItemCount() {
        return sectionKeys.size();
    }

    public void setItems(Map<String, List<AlbumID3>> albumMap) {
        this.albumMap = albumMap;
        // The view model hands over the sections already in display order (a LinkedHashMap);
        // sort anyway so any other map still comes out right.
        List<String> keys = new ArrayList<>(albumMap.keySet());
        if (!(albumMap instanceof LinkedHashMap)) {
            keys.sort(ReleaseTypeSections.SECTION_ORDER);
        }
        this.sectionKeys = keys;
        notifyDataSetChanged();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        ItemArtistReleaseSectionBinding item;

        ViewHolder(ItemArtistReleaseSectionBinding item) {
            super(item.getRoot());
            this.item = item;

            item.mainAlbumsSeeAllTextView.setOnClickListener(v -> {
                Bundle bundle = new Bundle();
                String sectionTitle = this.item.typeTitle.getText().toString();
                bundle.putString(Constants.ALBUM_LIST_TITLE, sectionTitle);

                String typeName = (String) this.item.mainAlbumsSeeAllTextView.getTag();
                List<AlbumID3> sectionAlbums = albumMap.getOrDefault(typeName, Collections.emptyList());
                bundle.putParcelableArrayList(Constants.ALBUMS_OBJECT, new ArrayList<>(sectionAlbums));
                Navigation.findNavController(v).navigate(R.id.albumListPageFragment, bundle);
            });
        }
    }
}
