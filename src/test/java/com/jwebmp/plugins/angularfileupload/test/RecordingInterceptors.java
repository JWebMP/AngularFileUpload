package com.jwebmp.plugins.angularfileupload.test;

import com.jwebmp.plugins.angularfileupload.OnFileUploadInterceptor;
import io.vertx.ext.web.FileUpload;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Interceptors discovered through the module descriptor of the test module, the way a consuming application provides
 * its own. They record what the route handed them so the tests can assert on the stored bytes.
 */
public final class RecordingInterceptors
{
    public record Received(String interceptor, String fileName, String contentType, Path stored, byte[] bytes,
                           Map<String, String> attributes)
    {
    }

    public static final List<Received> RECEIVED = new CopyOnWriteArrayList<>();

    private RecordingInterceptors()
    {
    }

    private static void record(String interceptor, FileUpload file, Path stored, Map<String, String> attributes)
    {
        try
        {
            RECEIVED.add(new Received(interceptor, file.fileName(), file.contentType(), stored, Files.readAllBytes(stored), attributes));
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /** The default (empty) name, as an application with one uploader would register it */
    public static class Default implements OnFileUploadInterceptor<Default>
    {
        @Override
        public void onUploadCompleted(FileUpload file, Path storedFile)
        {
            // the three argument variant below records
        }

        @Override
        public void onUploadCompleted(FileUpload file, Path storedFile, Map<String, String> formAttributes)
        {
            record("", file, storedFile, formAttributes);
        }
    }

    /** Tightens the route limit to ten bytes */
    public static class Small implements OnFileUploadInterceptor<Small>
    {
        @Override
        public String name()
        {
            return "small";
        }

        @Override
        public long maxFileSize()
        {
            return 10;
        }

        @Override
        public void onUploadCompleted(FileUpload file, Path storedFile)
        {
            record("small", file, storedFile, Map.of());
        }
    }

    /** Narrows the route to images */
    public static class Images implements OnFileUploadInterceptor<Images>
    {
        @Override
        public String name()
        {
            return "images";
        }

        @Override
        public List<String> allowedContentTypes()
        {
            return List.of("image/*", ".txt");
        }

        @Override
        public void onUploadCompleted(FileUpload file, Path storedFile)
        {
            record("images", file, storedFile, Map.of());
        }
    }

    /** Fails after the file is stored */
    public static class Boom implements OnFileUploadInterceptor<Boom>
    {
        @Override
        public String name()
        {
            return "boom";
        }

        @Override
        public void onUploadCompleted(FileUpload file, Path storedFile)
        {
            throw new IllegalStateException("interceptor failure under test");
        }
    }
}
