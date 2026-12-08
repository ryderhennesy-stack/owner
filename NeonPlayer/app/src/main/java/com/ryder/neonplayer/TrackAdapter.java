package com.ryder.neonplayer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

public class TrackAdapter extends BaseAdapter {

    public interface Listener {
        void onTrackClick(int position);

        void onFavoriteClick(int position);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final Store store;
    private final Listener listener;
    private List<Track> tracks;

    public TrackAdapter(Context context, Store store, List<Track> tracks, Listener listener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.store = store;
        this.tracks = tracks;
        this.listener = listener;
    }

    public void setTracks(List<Track> tracks) {
        this.tracks = tracks;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return tracks == null ? 0 : tracks.size();
    }

    @Override
    public Track getItem(int position) {
        return tracks.get(position);
    }

    @Override
    public long getItemId(int position) {
        return tracks.get(position).id;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_track, parent, false);
            holder = new ViewHolder();
            holder.index = convertView.findViewById(R.id.trackIndex);
            holder.title = convertView.findViewById(R.id.trackTitle);
            holder.subtitle = convertView.findViewById(R.id.trackSubtitle);
            holder.duration = convertView.findViewById(R.id.trackDuration);
            holder.fav = convertView.findViewById(R.id.btnFav);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final int pos = position;
        final Track track = getItem(position);

        holder.title.setText(track.title);
        holder.subtitle.setText(context.getString(R.string.unknown_artist).equals(track.artist)
                ? context.getString(R.string.unknown_artist) : track.artist);
        holder.duration.setText(formatTime(track.duration));
        holder.index.setText(String.format(Locale.US, "%d", position + 1));

        boolean fav = store.isFavorite(track.key());
        holder.fav.setImageResource(fav ? R.drawable.ic_heart_filled : R.drawable.ic_heart);

        convertView.setOnClickListener(v -> listener.onTrackClick(pos));
        holder.fav.setOnClickListener(v -> listener.onFavoriteClick(pos));
        return convertView;
    }

    public static String formatTime(long millis) {
        long totalSeconds = millis / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        if (minutes >= 60) {
            return String.format(Locale.US, "%d:%02d:%02d",
                    minutes / 60, minutes % 60, seconds);
        }
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    private static class ViewHolder {
        TextView index;
        TextView title;
        TextView subtitle;
        TextView duration;
        ImageButton fav;
    }
}
