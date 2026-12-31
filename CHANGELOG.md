# Ping For It Changelog

**Next release: `0.5.2-pfi-beta2`**

Changes since `0.5.2-pfi-beta1` (`fd15bf58`)

## Marker HUD

- Fixed a client crash that could occur when drawing marker text with
  shaders enabled in Iris. Even a single marker with several lines of text
  could trigger the crash.
- Fixed a bug that could draw nearby marker text before more distant text
  with some shader setups. Text at the same depth keeps its original draw
  order.

## Error handling and logs

- With **Logging Detail** set to **Detailed** or **Debug**, the client now
  logs why the HUD had to draw parts of a marker label or inventory
  tracking line separately. While a problem persists, the client suppresses
  repeat messages independently for markers and inventory tracking.
