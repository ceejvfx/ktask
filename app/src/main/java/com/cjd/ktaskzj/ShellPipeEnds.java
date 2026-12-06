package com.cjd.ktaskzj;

import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Parcelable;

/**
 * Hand-written parcelable matching ShellPipeEnds.aidl: the two pipe
 * ends of one {@link ShellProtocol} conversation. From the app's
 * point of view, {@code readEnd} carries the helper's answers and
 * {@code writeEnd} takes the app's requests.
 */
public final class ShellPipeEnds implements Parcelable {

    public ParcelFileDescriptor readEnd;
    public ParcelFileDescriptor writeEnd;

    public ShellPipeEnds() {
    }

    public ShellPipeEnds(ParcelFileDescriptor readEnd, ParcelFileDescriptor writeEnd) {
        this.readEnd = readEnd;
        this.writeEnd = writeEnd;
    }

    private ShellPipeEnds(Parcel in) {
        readEnd = in.readParcelable(ParcelFileDescriptor.class.getClassLoader());
        writeEnd = in.readParcelable(ParcelFileDescriptor.class.getClassLoader());
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeParcelable(readEnd, flags);
        dest.writeParcelable(writeEnd, flags);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<ShellPipeEnds> CREATOR = new Creator<ShellPipeEnds>() {
        @Override
        public ShellPipeEnds createFromParcel(Parcel in) {
            return new ShellPipeEnds(in);
        }

        @Override
        public ShellPipeEnds[] newArray(int size) {
            return new ShellPipeEnds[size];
        }
    };
}
