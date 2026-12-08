# AngularFileUpload

An Angular 22 file upload component for [JWebMP](https://github.com/JWebMP), with a Vert.x 5 upload route behind it.

* **Client** - a native `<input type="file">`, posted with Angular `HttpClient` (`reportProgress`), keeping its state in
  signals (`fileName`, `progress` 0-100, `status` = `idle | uploading | completed | rejected | failed`, `message`) so it
  renders without zone.js. Files that break the `accept` or `maxFileSize` inputs are rejected in the browser before
  anything is sent; `400`, `413` and `415` answers from the server are shown as rejected too.
* **Server** - `POST /angular-file-uploads`, mounted through the Guiced `VertxRouterConfigurator` SPI. Vert.x streams
  the multipart file to disk (nothing is buffered in memory); the route validates it, moves it to the upload directory
  and calls the matching `OnFileUploadInterceptor`.
* No third party npm package: `@angular/common/http` only. Licence: Apache-2.0.

```java
page.add(new AngularFileUpload<>("avatar")
        .setInterceptorName("avatars")
        .setAccept("image/*,.pdf")      // browser hint and client side check
        .setMaxFileSize(2_000_000L));   // client side check, the server enforces its own limit
```

```java
public class AvatarUploads implements OnFileUploadInterceptor<AvatarUploads> {
    public String name() { return "avatars"; }
    public long maxFileSize() { return 500_000; }            // optional, can only tighten the route limit
    public List<String> allowedContentTypes() { return List.of("image/*"); } // optional, can only narrow
    public void onUploadCompleted(FileUpload file, Path stored) { /* read the stored file */ }
}
```

Register the interceptor with `provides OnFileUploadInterceptor with ...` in your `module-info.java` (or
`META-INF/services`). Without a matching interceptor the file is still stored and a warning is logged.

## Server settings

System properties or environment variables, read on every request:

| Name | Default | Meaning |
| --- | --- | --- |
| `ANGULAR_FILE_UPLOAD_DIRECTORY` | `uploads/angular-file-uploads` | where accepted files are stored (`<uuid>-<safe name>`) |
| `ANGULAR_FILE_UPLOAD_MAX_BYTES` | `10485760` | largest accepted file |
| `ANGULAR_FILE_UPLOAD_ALLOWED_TYPES` | empty (any) | comma separated `image/png`, `image/*` or `.pdf` |

The server wide Guiced limits (`VERTX_MAX_BODY_SIZE`, `HTTP_UPLOADS_DIRECTORY`, `HTTP_HANDLE_FILE_UPLOADS`) still
apply underneath. The content type is the one the browser declares; it is a filter, not a content check.

## Responses

| Status | Meaning |
| --- | --- |
| `201` | stored, `{"status":"completed","files":[{"id","name","size","contentType"}]}` |
| `400` | no file, empty file, or more than one file (`no-file`, `empty-file`, `too-many-files`) |
| `413` | over the size limit (`too-large`); a declared `Content-Length` over the limit is refused before the body is read |
| `415` | not `multipart/form-data` (`unsupported-request`) or type not allowed (`type-not-allowed`) |
| `500` | an interceptor failed (`interceptor-failed`); the stored file is removed |

Refusals are `{"status":"rejected","reason":"...","message":"..."}` and leave no file behind.

## Build

Java 25, Maven 4, Vert.x 5: `mvn test` runs the rendering tests and an integration test that boots the Guiced Vert.x
server and posts real multipart uploads to it.
