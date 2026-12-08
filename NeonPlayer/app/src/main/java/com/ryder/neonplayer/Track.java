package com.ryder.neonplayer;

import android.os.Parcel;
import android.os.Parcelable;

public class Track implements Parcelable {
    public final long id;
    public final String title;
    public final String artist;
    public final String album;
    public final long duration;
    public final String path;
    public final long dateAdded;

    public Track(long id, String title, String artist, String album,
                 long duration, String path, long dateAdded) {
        this.id = id;
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.duration = duration;
        this.path = path;
        this.dateAdded = dateAdded;
    }

    protected Track(Parcel in) {
        id = in.readLong();
        title = in.readString();
        artist = in.readString();
        album = in.readString();
        duration = in.readLong();
        path = in.readString();
        dateAdded = in.readLong();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeLong(id);
        dest.writeString(title);
        dest.writeString(artist);
        dest.writeString(album);
        dest.writeLong(duration);
        dest.writeString(path);
        dest.writeLong(dateAdded);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<Track> CREATOR = new Creator<Track>() {
        @Override
        public Track createFromParcel(Parcel in) {
            return new Track(in);
        }

        @Override
        public Track[] newArray(int size) {
            return new Track[size];
        }
    };

    public String key() {
        return path != null && !path.isEmpty() ? path : String.valueOf(id);
    }
}
