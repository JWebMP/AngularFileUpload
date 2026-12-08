package com.jwebmp.plugins.angularfileupload;

import com.guicedee.client.Environment;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The server side limits of the upload route.
 * <p>
 * Every value is read from a system property or environment variable of the same name each time a request arrives, so
 * a deployment can tune the route without code:
 * <ul>
 *     <li>{@value #DIRECTORY_PROPERTY} - where accepted files are stored, default {@value #DEFAULT_DIRECTORY}</li>
 *     <li>{@value #MAX_FILE_SIZE_PROPERTY} - the largest accepted file in bytes, default 10 MiB</li>
 *     <li>{@value #ALLOWED_TYPES_PROPERTY} - a comma separated list of accepted content types
 *     ({@code image/png}), type wildcards ({@code image/*}) or file extensions ({@code .pdf}); empty accepts any
 *     type</li>
 * </ul>
 * The content type is the one declared by the browser, it is a filter for well behaved clients and not a content
 * check; an {@link OnFileUploadInterceptor} that needs to trust the bytes must inspect the stored file itself.
 *
 * @param directory           the directory accepted files are moved into
 * @param maxFileSize         the largest accepted file in bytes, always positive
 * @param allowedContentTypes the accepted content types, type wildcards and extensions; empty accepts everything
 */
public record AngularFileUploadSettings(Path directory, long maxFileSize, List<String> allowedContentTypes)
{
    public static final String DIRECTORY_PROPERTY = "ANGULAR_FILE_UPLOAD_DIRECTORY";
    public static final String MAX_FILE_SIZE_PROPERTY = "ANGULAR_FILE_UPLOAD_MAX_BYTES";
    public static final String ALLOWED_TYPES_PROPERTY = "ANGULAR_FILE_UPLOAD_ALLOWED_TYPES";

    public static final String DEFAULT_DIRECTORY = "uploads/angular-file-uploads";
    public static final long DEFAULT_MAX_FILE_SIZE = 10L * 1024 * 1024;

    public AngularFileUploadSettings
    {
        if (directory == null)
        {
            throw new IllegalArgumentException("An upload directory is required");
        }
        if (maxFileSize <= 0)
        {
            throw new IllegalArgumentException("The maximum file size must be positive, was " + maxFileSize);
        }
        allowedContentTypes = allowedContentTypes == null ? List.of() : List.copyOf(allowedContentTypes);
    }

    /**
     * Reads the settings from system properties and environment variables, falling back to the defaults.
     *
     * @return the current settings
     * @throws IllegalArgumentException if the size is not a positive number
     */
    public static AngularFileUploadSettings fromEnvironment()
    {
        String directory = Environment.getSystemPropertyOrEnvironment(DIRECTORY_PROPERTY, DEFAULT_DIRECTORY);
        String size = Environment.getSystemPropertyOrEnvironment(MAX_FILE_SIZE_PROPERTY, "");
        String types = Environment.getSystemPropertyOrEnvironment(ALLOWED_TYPES_PROPERTY, "");
        long max;
        try
        {
            max = size == null || size.isBlank() ? DEFAULT_MAX_FILE_SIZE : Long.parseLong(size.trim());
        }
        catch (NumberFormatException e)
        {
            throw new IllegalArgumentException(MAX_FILE_SIZE_PROPERTY + " must be a number of bytes, was '" + size + "'", e);
        }
        return new AngularFileUploadSettings(Path.of(directory), max, parseTypes(types));
    }

    /**
     * Splits a comma separated list of content types, wildcards and extensions.
     *
     * @param list the comma separated list, may be null
     * @return the trimmed, lower case entries
     */
    public static List<String> parseTypes(String list)
    {
        if (list == null || list.isBlank())
        {
            return List.of();
        }
        return Arrays.stream(list.split(","))
                     .map(String::trim)
                     .filter(s -> !s.isEmpty())
                     .map(s -> s.toLowerCase(Locale.ROOT))
                     .toList();
    }

    public AngularFileUploadSettings withDirectory(Path directory)
    {
        return new AngularFileUploadSettings(directory, maxFileSize, allowedContentTypes);
    }

    public AngularFileUploadSettings withMaxFileSize(long maxFileSize)
    {
        return new AngularFileUploadSettings(directory, maxFileSize, allowedContentTypes);
    }

    public AngularFileUploadSettings withAllowedContentTypes(List<String> allowedContentTypes)
    {
        return new AngularFileUploadSettings(directory, maxFileSize, allowedContentTypes);
    }

    /**
     * Tests a file against a list of content types, wildcards and extensions.
     *
     * @param allowed     the accepted entries; an empty list accepts everything
     * @param contentType the declared content type, may be null
     * @param fileName    the original file name, may be null
     * @return true when the file is accepted
     */
    public static boolean matches(List<String> allowed, String contentType, String fileName)
    {
        if (allowed == null || allowed.isEmpty())
        {
            return true;
        }
        String type = contentType == null ? "" : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        for (String entry : allowed)
        {
            String e = entry.trim().toLowerCase(Locale.ROOT);
            if (e.equals("*/*") || e.equals("*"))
            {
                return true;
            }
            if (e.startsWith("."))
            {
                if (name.endsWith(e))
                {
                    return true;
                }
            }
            else if (e.endsWith("/*"))
            {
                if (type.startsWith(e.substring(0, e.length() - 1)))
                {
                    return true;
                }
            }
            else if (e.equals(type))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Tests a file against the configured accepted types.
     *
     * @param contentType the declared content type, may be null
     * @param fileName    the original file name, may be null
     * @return true when the file is accepted
     */
    public boolean allows(String contentType, String fileName)
    {
        return matches(allowedContentTypes, contentType, fileName);
    }
}
