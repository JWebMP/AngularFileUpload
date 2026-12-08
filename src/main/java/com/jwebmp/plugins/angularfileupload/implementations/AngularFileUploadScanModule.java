package com.jwebmp.plugins.angularfileupload.implementations;

import com.guicedee.client.services.config.IGuiceScanModuleInclusions;
import jakarta.validation.constraints.NotNull;

import java.util.Set;

/**
 * Includes the Angular File Upload module in the Guice classpath scan so the upload route and component are
 * discovered.
 */
public class AngularFileUploadScanModule implements IGuiceScanModuleInclusions<AngularFileUploadScanModule>
{
    @Override
    public @NotNull Set<String> includeModules()
    {
        return Set.of("com.jwebmp.angular.fileupload");
    }
}
