import com.guicedee.client.services.config.IGuiceScanModuleInclusions;
import com.guicedee.vertx.web.spi.VertxRouterConfigurator;
import com.jwebmp.plugins.angularfileupload.implementations.AngularFileUploadRouterConfiguration;
import com.jwebmp.plugins.angularfileupload.implementations.AngularFileUploadScanModule;

module com.jwebmp.angular.fileupload {
    uses com.jwebmp.plugins.angularfileupload.OnFileUploadInterceptor;

    exports com.jwebmp.plugins.angularfileupload;

    requires transitive com.jwebmp.core;
    requires transitive com.jwebmp.core.base.angular.client;
    requires transitive com.guicedee.vertx.web;
    requires transitive io.vertx.web;
    requires transitive io.vertx.core;
    requires com.guicedee.client;
    requires static com.jwebmp.core.angular;
    requires jakarta.validation;
    requires java.logging;

    provides VertxRouterConfigurator with
            AngularFileUploadRouterConfiguration;
    provides IGuiceScanModuleInclusions with
            AngularFileUploadScanModule;

    opens com.jwebmp.plugins.angularfileupload to
            com.google.guice,
            com.jwebmp.core,
            com.jwebmp.core.angular,
            tools.jackson.databind;
    opens com.jwebmp.plugins.angularfileupload.implementations to
            com.google.guice,
            com.jwebmp.core,
            com.jwebmp.core.angular,
            tools.jackson.databind;
}
