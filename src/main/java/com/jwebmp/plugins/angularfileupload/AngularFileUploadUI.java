package com.jwebmp.plugins.angularfileupload;

import com.jwebmp.core.Component;
import com.jwebmp.core.base.html.Button;
import com.jwebmp.core.base.html.DivSimple;
import com.jwebmp.core.base.html.ProgressBar;

/**
 * The visible part of the upload component: the selected file name, a button that opens the file chooser, a progress
 * bar while a file is being sent and a status message for the outcome.
 * <p>
 * The bindings read the signals of the generated {@link AngularFileUpload} component ({@code fileName},
 * {@code progress}, {@code status}, {@code message}).
 *
 * @param <J> the concrete UI type
 */
@SuppressWarnings("unchecked")
public class AngularFileUploadUI<J extends AngularFileUploadUI<J>> extends DivSimple<J>
{
    private final String fileUploadId;
    private Component<?, ?, ?, ?, ?> uploadButton;
    private final ProgressBar<?> progress;
    private final DivSimple<?> message;

    public AngularFileUploadUI(String fileUploadId)
    {
        this.fileUploadId = fileUploadId;
        addClass("file-upload");
        setText("{{fileName() || \"No file uploaded yet.\"}}");
        uploadButton = new Button<>("Upload");
        setRenderTextBeforeChildren(true);

        progress = new ProgressBar<>();
        progress.addClass("file-upload-progress");
        progress.addAttribute("max", "100");
        progress.addAttribute("[value]", "progress()");
        progress.addAttribute("[hidden]", "status() !== 'uploading' && status() !== 'completed'");

        message = new DivSimple<>();
        message.addClass("file-upload-message");
        message.addAttribute("role", "status");
        message.addAttribute("[attr.data-status]", "status()");
        message.setText("{{message()}}");
    }

    public Component<?, ?, ?, ?, ?> getUploadButton()
    {
        return uploadButton;
    }

    public J setUploadButton(Component<?, ?, ?, ?, ?> uploadButton)
    {
        this.uploadButton = uploadButton;
        return (J) this;
    }

    public ProgressBar<?> getProgress()
    {
        return progress;
    }

    public DivSimple<?> getMessage()
    {
        return message;
    }

    @Override
    protected void init()
    {
        add(uploadButton);
        uploadButton.addAttribute("(click)", "fileUpload" + fileUploadId + ".click()");
        uploadButton.addAttribute("[disabled]", "status() === 'uploading'");
        add(progress);
        add(message);
        super.init();
    }
}
