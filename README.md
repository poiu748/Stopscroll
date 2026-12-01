# stopScroll

## Android API address

For the Android emulator, the API host address is `http://10.0.2.2:8081/`.
The backend Docker Compose setup currently publishes the API on host port `8081`.

To run on a physical Android device on the same Wi-Fi network, set
`STOPSCROLL_API_BASE_URL` to `http://<pc-lan-ip>:8081/` in `gradle.properties`.

## Daily app limits

The Android accessibility service checks the foreground app every two seconds.
When a saved limit is reached, it records the local `blockedDate` in Room and
shows a blocking screen with a button to return to the home screen. A block
applies only when its date matches the device's current local date, so it
expires automatically at midnight. Android rebinds an enabled accessibility
service after device restarts; the service does not need a separate boot
receiver or the "display over other apps" permission.
