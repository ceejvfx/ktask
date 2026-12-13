/*
 * This file is auto-generated.  DO NOT MODIFY.
 */
package com.cjd.ktaskzj;
// The whole Shizuku surface of K-Task: connect() opens one
// ShellProtocol conversation over pipes (see ShellShizukuService).
// Everything else — every shell command the app runs — travels
// over that conversation, so this interface never changes when
// the app learns a new command.
public interface IShellPipe extends android.os.IInterface
{
  /** Default implementation for IShellPipe. */
  public static class Default implements com.cjd.ktaskzj.IShellPipe
  {
    @Override public com.cjd.ktaskzj.ShellPipeEnds connect() throws android.os.RemoteException
    {
      return null;
    }
    // Shizuku calls this (transaction 16777114 by convention) when
    // the service should shut down.
    @Override public void destroy() throws android.os.RemoteException
    {
    }
    @Override
    public android.os.IBinder asBinder() {
      return null;
    }
  }
  /** Local-side IPC implementation stub class. */
  public static abstract class Stub extends android.os.Binder implements com.cjd.ktaskzj.IShellPipe
  {
    /** Construct the stub at attach it to the interface. */
    public Stub()
    {
      this.attachInterface(this, DESCRIPTOR);
    }
    /**
     * Cast an IBinder object into an com.cjd.ktaskzj.IShellPipe interface,
     * generating a proxy if needed.
     */
    public static com.cjd.ktaskzj.IShellPipe asInterface(android.os.IBinder obj)
    {
      if ((obj==null)) {
        return null;
      }
      android.os.IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
      if (((iin!=null)&&(iin instanceof com.cjd.ktaskzj.IShellPipe))) {
        return ((com.cjd.ktaskzj.IShellPipe)iin);
      }
      return new com.cjd.ktaskzj.IShellPipe.Stub.Proxy(obj);
    }
    @Override public android.os.IBinder asBinder()
    {
      return this;
    }
    @Override public boolean onTransact(int code, android.os.Parcel data, android.os.Parcel reply, int flags) throws android.os.RemoteException
    {
      java.lang.String descriptor = DESCRIPTOR;
      if (code >= android.os.IBinder.FIRST_CALL_TRANSACTION && code <= android.os.IBinder.LAST_CALL_TRANSACTION) {
        data.enforceInterface(descriptor);
      }
      switch (code)
      {
        case INTERFACE_TRANSACTION:
        {
          reply.writeString(descriptor);
          return true;
        }
      }
      switch (code)
      {
        case TRANSACTION_connect:
        {
          com.cjd.ktaskzj.ShellPipeEnds _result = this.connect();
          reply.writeNoException();
          _Parcel.writeTypedObject(reply, _result, android.os.Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
          break;
        }
        case TRANSACTION_destroy:
        {
          this.destroy();
          reply.writeNoException();
          break;
        }
        default:
        {
          return super.onTransact(code, data, reply, flags);
        }
      }
      return true;
    }
    private static class Proxy implements com.cjd.ktaskzj.IShellPipe
    {
      private android.os.IBinder mRemote;
      Proxy(android.os.IBinder remote)
      {
        mRemote = remote;
      }
      @Override public android.os.IBinder asBinder()
      {
        return mRemote;
      }
      public java.lang.String getInterfaceDescriptor()
      {
        return DESCRIPTOR;
      }
      @Override public com.cjd.ktaskzj.ShellPipeEnds connect() throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        com.cjd.ktaskzj.ShellPipeEnds _result;
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          boolean _status = mRemote.transact(Stub.TRANSACTION_connect, _data, _reply, 0);
          _reply.readException();
          _result = _Parcel.readTypedObject(_reply, com.cjd.ktaskzj.ShellPipeEnds.CREATOR);
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
        return _result;
      }
      // Shizuku calls this (transaction 16777114 by convention) when
      // the service should shut down.
      @Override public void destroy() throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          boolean _status = mRemote.transact(Stub.TRANSACTION_destroy, _data, _reply, 0);
          _reply.readException();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
      }
    }
    static final int TRANSACTION_connect = (android.os.IBinder.FIRST_CALL_TRANSACTION + 1);
    static final int TRANSACTION_destroy = (android.os.IBinder.FIRST_CALL_TRANSACTION + 16777114);
  }
  public static final java.lang.String DESCRIPTOR = "com.cjd.ktaskzj.IShellPipe";
  public com.cjd.ktaskzj.ShellPipeEnds connect() throws android.os.RemoteException;
  // Shizuku calls this (transaction 16777114 by convention) when
  // the service should shut down.
  public void destroy() throws android.os.RemoteException;
  /** @hide */
  static class _Parcel {
    static private <T> T readTypedObject(
        android.os.Parcel parcel,
        android.os.Parcelable.Creator<T> c) {
      if (parcel.readInt() != 0) {
          return c.createFromParcel(parcel);
      } else {
          return null;
      }
    }
    static private <T extends android.os.Parcelable> void writeTypedObject(
        android.os.Parcel parcel, T value, int parcelableFlags) {
      if (value != null) {
        parcel.writeInt(1);
        value.writeToParcel(parcel, parcelableFlags);
      } else {
        parcel.writeInt(0);
      }
    }
  }
}
