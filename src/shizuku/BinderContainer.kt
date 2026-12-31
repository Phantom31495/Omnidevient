package moe.shizuku.api

import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable

/**
 * Wire-compatibility shim, house-written (v2.10.0).
 *
 * The Shizuku server deposits its binder into a client app by calling
 * the client's provider with a Bundle whose value is a Parcelable of
 * exactly this class name holding one strong binder. The class name
 * is part of the wire protocol: Android unmarshals by name, so a
 * differently-named house class would fail with ClassNotFoundException
 * before our code ever saw the binder. This minimal implementation
 * (one binder field, CREATOR) speaks that protocol; no upstream code
 * is copied and no binary is vendored. Study:
 * hidden_files/study-shizuku-modules-v210.md.
 */
class BinderContainer : Parcelable {

    @JvmField
    var binder: IBinder? = null

    constructor(binder: IBinder?) {
        this.binder = binder
    }

    private constructor(parcel: Parcel) {
        binder = parcel.readStrongBinder()
    }

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeStrongBinder(binder)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<BinderContainer> = object : Parcelable.Creator<BinderContainer> {
            override fun createFromParcel(source: Parcel): BinderContainer = BinderContainer(source)
            override fun newArray(size: Int): Array<BinderContainer?> = arrayOfNulls(size)
        }
    }
}
