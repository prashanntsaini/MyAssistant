# v13 (version 5.2): attach menu with Camera / Photos / Files, up to 20 at once

Not compiled here (no Android SDK). The Kotlin files were syntax-checked and the file-bundling logic was tested on its own.
If Android Studio shows a red error, send the exact line.

- **New attach popup.** The paperclip now opens a rounded popup (like the Gemini one): **Camera**, **Photos**, **Files**,
  each with its icon in a round tile. It opens above the button.
- **Limit: 20 in total.** Photos, files and camera pictures share one limit of 20 per message. A small counter shows
  "3 / 20 added" in the popup and above the input box. At 20 the three buttons switch off. If you pick more than fit,
  the first ones are added and a note says the rest were left out.
- **Photos:** the system photo picker, many at once (images only).
- **Files:** any files, many at once (text, code, zip, PDF, photos).
- **Camera:** takes one picture and adds it; open the popup again for the next. Pictures are saved briefly in the app's
  private cache (`file_paths.xml` + a FileProvider) and cleaned after a day. No CAMERA permission is needed.
- **Strip above the input box:** one chip per file with its own X, plus "Remove all". Taking one file away does not
  turn the rest into a new message.
- **In the chat:** one file shows as before; several show as a row of small cards you can scroll sideways.
- **Sharing from other apps:** sharing several photos or PDFs at once (SEND_MULTIPLE) now works too.
- **How the AI gets them:** all files are sent as one message. Each file's text sits under its own heading, and
  pictures are numbered in order. When many files are attached, pictures are made a little smaller and PDFs give 3
  pages each (instead of 5) so everything fits. Very large sets are cut at about 150,000 characters of text and
  12 MB of pictures, and the assistant is told that something was left out.
- Phone actions stay off while files are attached (unchanged), and `edit_image` works on the first attached photo.

Files changed: `agent/Attachment.kt`, `ui/AssistantViewModel.kt`, `ui/HomeScreen.kt`, `MainActivity.kt`,
`AndroidManifest.xml`; new: `res/xml/file_paths.xml`, `res/drawable/ic_camera.xml`, `ic_photo.xml`, `ic_clip.xml`.
