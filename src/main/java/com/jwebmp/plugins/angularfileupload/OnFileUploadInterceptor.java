package com.jwebmp.plugins.angularfileupload;

import com.guicedee.client.services.IDefaultService;
import io.vertx.ext.web.FileUpload;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Interceptor for when a file is uploaded. Implementations are discovered through the {@link java.util.ServiceLoader}
 * and selected by the {@code interceptorName} the component posts with the file.
 * <p>
 * The file is streamed to disk by Vert.x and moved into the configured upload directory
 * ({@link AngularFileUploadSettings}) before the interceptor runs, so it is never held in memory; read it from the
 * stored path. Callbacks run on a Vert.x worker thread, blocking IO is fine.
 * <p>
 * An interceptor can only tighten the route wide limits: {@link #maxFileSize()} and
 * {@link #allowedContentTypes()} narrow what the route configured, they cannot widen it.
 */
public interface OnFileUploadInterceptor<J extends OnFileUploadInterceptor<J>> extends IDefaultService<J>
{
    /**
     * The name of the uploader to use - identifies which interceptor to use
     *
     * @return the name matched against the {@code interceptorName} posted by the component, empty by default
     */
    default String name()
    {
        return "";
    }

    /**
     * A file size limit for this interceptor, applied when it is lower than the route limit.
     *
     * @return the largest accepted size in bytes, zero or less to use the route limit
     */
    default long maxFileSize()
    {
        return 0;
    }

    /**
     * Content types, type wildcards ({@code image/*}) or extensions ({@code .pdf}) this interceptor accepts, applied in
     * addition to the route accepted types.
     *
     * @return the accepted entries, empty to use the route configuration alone
     */
    default List<String> allowedContentTypes()
    {
        return List.of();
    }

    /**
     * Occurs when a file has been successfully uploaded and stored.
     *
     * @param file       the Vert.x description of the upload, its {@code uploadedFileName()} is the temporary file that no
     *                   longer exists
     * @param storedFile the stored file in the upload directory
     */
    void onUploadCompleted(FileUpload file, Path storedFile);

    /**
     * Occurs when a file has been successfully uploaded and stored, with the other fields of the form.
     *
     * @param file           the Vert.x description of the upload
     * @param storedFile     the stored file in the upload directory
     * @param formAttributes the other form fields posted with the file ({@code id}, {@code interceptorName}, ...)
     */
    default void onUploadCompleted(FileUpload file, Path storedFile, Map<String, String> formAttributes)
    {
        onUploadCompleted(file, storedFile);
    }
}
