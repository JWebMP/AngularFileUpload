package com.jwebmp.plugins.angularfileupload.implementations;

import com.guicedee.client.IGuiceContext;
import com.guicedee.vertx.web.spi.VertxRouterConfigurator;
import com.jwebmp.plugins.angularfileupload.AngularFileUploadSettings;
import com.jwebmp.plugins.angularfileupload.OnFileUploadInterceptor;
import io.vertx.core.Future;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.FileUpload;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Mounts {@code POST /angular-file-uploads}, the endpoint the {@code angular-file-upload} component posts to.
 * <p>
 * The Guiced Vert.x web server has already put a {@code BodyHandler} in front of every route, which streams multipart
 * file parts to disk instead of holding them in memory. This route then validates the stored upload, moves it into the
 * configured upload directory and tells the matching {@link OnFileUploadInterceptor} services where it is. Answers:
 * <ul>
 *     <li>{@code 201} - stored, body {@code {"status":"completed","files":[{"id","name","size","contentType"}]}}</li>
 *     <li>{@code 400} - no file, an empty file, or more than one file in the request</li>
 *     <li>{@code 413} - the file is larger than the configured limit; a declared {@code Content-Length} over the limit is
 *     refused before the body is read</li>
 *     <li>{@code 415} - the request is not {@code multipart/form-data}, or the file type is not allowed</li>
 *     <li>{@code 500} - an interceptor failed; the stored file is removed</li>
 * </ul>
 * Every refusal is {@code {"status":"rejected","reason":"...","message":"..."}} and leaves no file behind.
 * Limits come from {@link AngularFileUploadSettings}.
 */
public class AngularFileUploadRouterConfiguration implements VertxRouterConfigurator<AngularFileUploadRouterConfiguration>
{
    public static final String UPLOAD_PATH = "/angular-file-uploads";

    /**
     * Headroom for the form fields and multipart framing around the file when judging a declared Content-Length
     */
    static final long FORM_OVERHEAD_BYTES = 256L * 1024;

    private static final Logger log = Logger.getLogger(AngularFileUploadRouterConfiguration.class.getName());

    private final Supplier<AngularFileUploadSettings> settings;

    public AngularFileUploadRouterConfiguration()
    {
        this(AngularFileUploadSettings::fromEnvironment);
    }

    /**
     * @param settings supplies the limits, read on every request
     */
    public AngularFileUploadRouterConfiguration(Supplier<AngularFileUploadSettings> settings)
    {
        this.settings = settings;
    }

    @Override
    public Router builder(Router router)
    {
        // Runs before the server wide BodyHandler, so an oversized upload is refused without being read
        router.post(UPLOAD_PATH)
              .order(-1000)
              .handler(this::refuseOversizedRequest);
        router.post(UPLOAD_PATH)
              .handler(this::upload);
        return router;
    }

    private void refuseOversizedRequest(RoutingContext ctx)
    {
        String declared = ctx.request()
                             .getHeader(HttpHeaders.CONTENT_LENGTH);
        if (declared != null)
        {
            try
            {
                long length = Long.parseLong(declared.trim());
                long limit = settings.get()
                                     .maxFileSize() + FORM_OVERHEAD_BYTES;
                if (length > limit)
                {
                    reject(ctx, 413, "too-large", "The upload is larger than the " + settings.get()
                                                                                              .maxFileSize() + " byte limit");
                    return;
                }
            }
            catch (NumberFormatException ignored)
            {
                // a malformed length is left to the HTTP layer
            }
        }
        ctx.next();
    }

    private void upload(RoutingContext ctx)
    {
        AngularFileUploadSettings config = settings.get();
        String contentType = ctx.request()
                                .getHeader(HttpHeaders.CONTENT_TYPE);
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT)
                                               .startsWith("multipart/form-data"))
        {
            reject(ctx, 415, "unsupported-request", "Uploads must be sent as multipart/form-data");
            return;
        }
        List<FileUpload> uploads = ctx.fileUploads();
        if (uploads.isEmpty())
        {
            reject(ctx, 400, "no-file", "No file was sent");
            return;
        }
        if (uploads.size() > 1)
        {
            reject(ctx, 400, "too-many-files", "Send one file per request");
            return;
        }
        FileUpload upload = uploads.getFirst();
        Map<String, String> attributes = new HashMap<>();
        ctx.request()
           .formAttributes()
           .forEach(entry -> attributes.put(entry.getKey(), entry.getValue()));
        String interceptorName = attributes.getOrDefault("interceptorName", "");

        List<OnFileUploadInterceptor<?>> interceptors = interceptors(interceptorName);
        long max = config.maxFileSize();
        for (OnFileUploadInterceptor<?> interceptor : interceptors)
        {
            if (interceptor.maxFileSize() > 0)
            {
                max = Math.min(max, interceptor.maxFileSize());
            }
        }
        if (upload.size() <= 0)
        {
            reject(ctx, 400, "empty-file", "The file is empty");
            return;
        }
        if (upload.size() > max)
        {
            reject(ctx, 413, "too-large", "The file is larger than the " + max + " byte limit");
            return;
        }
        boolean typeAllowed = config.allows(upload.contentType(), upload.fileName());
        for (OnFileUploadInterceptor<?> interceptor : interceptors)
        {
            typeAllowed &= AngularFileUploadSettings.matches(interceptor.allowedContentTypes(), upload.contentType(), upload.fileName());
        }
        if (!typeAllowed)
        {
            reject(ctx, 415, "type-not-allowed", "Files of type '" + upload.contentType() + "' are not accepted");
            return;
        }

        String storedName = UUID.randomUUID() + "-" + safeName(upload.fileName());
        Path target = config.directory()
                            .toAbsolutePath()
                            .normalize()
                            .resolve(storedName);
        var fileSystem = ctx.vertx()
                            .fileSystem();
        fileSystem.mkdirs(target.getParent()
                                .toString())
                  .compose(done -> fileSystem.move(upload.uploadedFileName(), target.toString()))
                  .compose(moved -> ctx.vertx()
                                       .<Void>executeBlocking(() -> {
                                           for (OnFileUploadInterceptor<?> interceptor : interceptors)
                                           {
                                               interceptor.onUploadCompleted(upload, target, Map.copyOf(attributes));
                                           }
                                           return null;
                                       })
                                       .recover(failure -> {
                                           log.log(Level.SEVERE, "A file upload interceptor failed for " + upload.fileName(), failure);
                                           return fileSystem.delete(target.toString())
                                                            .otherwiseEmpty()
                                                            .compose(x -> Future.failedFuture(new InterceptorFailure(failure)));
                                       }))
                  .onSuccess(done -> {
                      if (interceptors.isEmpty())
                      {
                          log.warning("There are no file upload interceptors named '" + interceptorName
                                              + "'; the file was stored. Implement OnFileUploadInterceptor to use it.");
                      }
                      JsonObject file = new JsonObject().put("id", storedName)
                                                        .put("name", upload.fileName())
                                                        .put("size", upload.size())
                                                        .put("contentType", upload.contentType());
                      respond(ctx, 201, new JsonObject().put("status", "completed")
                                                        .put("files", new JsonArray().add(file)));
                  })
                  .onFailure(failure -> {
                      if (failure instanceof InterceptorFailure)
                      {
                          respond(ctx, 500, rejection("interceptor-failed", "The upload could not be processed"));
                      }
                      else
                      {
                          log.log(Level.SEVERE, "Could not store the upload " + upload.fileName(), failure);
                          cleanUp(ctx, uploads);
                          respond(ctx, 500, rejection("store-failed", "The upload could not be stored"));
                      }
                  });
    }

    private static final class InterceptorFailure extends RuntimeException
    {
        InterceptorFailure(Throwable cause)
        {
            super(cause);
        }
    }

    @SuppressWarnings("rawtypes")
    private static List<OnFileUploadInterceptor<?>> interceptors(String name)
    {
        List<OnFileUploadInterceptor<?>> matching = new ArrayList<>();
        for (ServiceLoader.Provider<OnFileUploadInterceptor> provider : ServiceLoader.load(OnFileUploadInterceptor.class)
                                                                                      .stream()
                                                                                      .toList())
        {
            OnFileUploadInterceptor<?> interceptor = (OnFileUploadInterceptor<?>) IGuiceContext.get(provider.type());
            if (interceptor.name()
                           .equals(name))
            {
                matching.add(interceptor);
            }
        }
        return matching;
    }

    /**
     * The original name reduced to characters that are safe in a file name on any platform
     */
    static String safeName(String original)
    {
        String name = original == null ? "" : original;
        int separator = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        name = name.substring(separator + 1)
                   .replaceAll("[^A-Za-z0-9._-]", "_")
                   .replaceAll("^\\.+", "");
        if (name.length() > 100)
        {
            name = name.substring(name.length() - 100);
        }
        return name.isEmpty() ? "upload" : name;
    }

    private static JsonObject rejection(String reason, String message)
    {
        return new JsonObject().put("status", "rejected")
                               .put("reason", reason)
                               .put("message", message);
    }

    private void reject(RoutingContext ctx, int status, String reason, String message)
    {
        cleanUp(ctx, ctx.fileUploads());
        respond(ctx, status, rejection(reason, message));
    }

    /**
     * Removes the temporary files of a refused request; the BodyHandler may already do so, whichever runs first wins
     */
    private static void cleanUp(RoutingContext ctx, List<FileUpload> uploads)
    {
        var fileSystem = ctx.vertx()
                            .fileSystem();
        for (FileUpload upload : uploads)
        {
            fileSystem.exists(upload.uploadedFileName())
                      .compose(exists -> exists ? fileSystem.delete(upload.uploadedFileName()) : Future.succeededFuture())
                      .onFailure(failure -> log.log(Level.FINE, "Could not remove " + upload.uploadedFileName(), failure));
        }
    }

    private static void respond(RoutingContext ctx, int status, JsonObject body)
    {
        ctx.response()
           .setStatusCode(status)
           .putHeader(HttpHeaders.CONTENT_TYPE, "application/json")
           .end(body.encode());
    }
}
