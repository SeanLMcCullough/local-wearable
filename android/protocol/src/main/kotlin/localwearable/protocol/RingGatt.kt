package localwearable.protocol

/** The only service and characteristics this project uses. Never write to any other. */
public object RingGatt {
    public const val SERVICE: String = "000056ff-0000-1000-8000-00805f9b34fb"
    public const val WRITE: String = "000033f3-0000-1000-8000-00805f9b34fb"
    public const val NOTIFY: String = "000033f4-0000-1000-8000-00805f9b34fb"

    internal const val FRAME_LENGTH = 20
}
