package qupath.ext.annotationfilter;

import java.util.Locale;
import java.util.Optional;

import java.io.IOException;
import java.io.InputStream;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import qupath.lib.common.Version;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.extensions.QuPathExtension;
import qupath.lib.gui.viewer.OverlayOptions;
import qupath.lib.gui.viewer.QuPathViewer;
import qupath.lib.objects.PathObject;

/**
 * Adds a toolbar button that hides all annotations not matching a name and/or
 * ID.
 */
public class AnnotationFilterExtension implements QuPathExtension {

    private static final int ICON_SIZE = 16;
    // Position in the toolbar: 0 = very first item
    private static final int TOOLBAR_INDEX = 0;

    private boolean isInstalled = false;

    // Remember the last filter so the dialog reopens with it
    private String lastName = "";
    private String lastId = "";

    @Override
    public void installExtension(QuPathGUI qupath) {
        if (isInstalled)
            return;
        isInstalled = true;
        if (Platform.isFxApplicationThread())
            addToolbarButton(qupath);
        else
            Platform.runLater(() -> addToolbarButton(qupath));
    }

    @Override
    public String getName() {
        return "Annotation filter";
    }

    @Override
    public String getDescription() {
        return "Hide annotations that don't match a given name or ID";
    }

    @Override
    public Version getQuPathVersion() {
        return Version.parse("v0.7.0");
    }

    private void addToolbarButton(QuPathGUI qupath) {
        Button button = new Button();
        button.setTooltip(new Tooltip("Filter annotations by name or ID"));
        button.setAccessibleText("Filter annotations");
        button.setOnAction(e -> showDialog(qupath));

        Image icon = loadIcon();
        if (icon != null) {
            ImageView view = new ImageView(icon);
            view.setFitWidth(ICON_SIZE);
            view.setFitHeight(ICON_SIZE);
            view.setPreserveRatio(true);
            view.setSmooth(true);
            button.setGraphic(view);
        } else {
            // Fallback so the button is never blank if filter.png is missing
            button.setText("Filter annotations");
        }

        var items = qupath.getToolBar().getItems();
        int index = Math.min(TOOLBAR_INDEX, items.size());
        items.add(index, button);
        items.add(index + 1, new Separator(Orientation.VERTICAL));
    }

    private static Image loadIcon() {
        try (InputStream stream = AnnotationFilterExtension.class.getResourceAsStream("filter.png")) {
            if (stream == null)
                return null;
            Image image = new Image(stream);
            return image.isError() ? null : image;
        } catch (IOException e) {
            return null;
        }
    }

    private void showDialog(QuPathGUI qupath) {
        TextField nameField = new TextField(lastName);
        nameField.setPromptText("Full or partial name");
        TextField idField = new TextField(lastId);
        idField.setPromptText("Full or partial object ID");
        idField.setPrefColumnCount(28);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(10));
        grid.addRow(0, new Label("Name:"), nameField);
        grid.addRow(1, new Label("ID:"), idField);
        GridPane.setHgrow(nameField, Priority.ALWAYS);
        GridPane.setHgrow(idField, Priority.ALWAYS);

        ButtonType applyType = new ButtonType("Apply", ButtonBar.ButtonData.OK_DONE);
        ButtonType showAllType = new ButtonType("Show all", ButtonBar.ButtonData.LEFT);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(qupath.getStage());
        dialog.setTitle("Filter annotations");
        dialog.setHeaderText("Annotations that don't match are hidden.\nEmpty fields are ignored.");
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(applyType, showAllType, ButtonType.CANCEL);
        Platform.runLater(nameField::requestFocus);

        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get() == ButtonType.CANCEL)
            return;

        if (result.get() == showAllType) {
            lastName = "";
            lastId = "";
        } else {
            lastName = clean(nameField.getText());
            lastId = clean(idField.getText());
        }
        applyFilter(qupath, lastName, lastId);
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    private static void applyFilter(QuPathGUI qupath, String name, String id) {
        OverlayOptions options = qupath.getOverlayOptions();
        if (name.isEmpty() && id.isEmpty()) {
            options.resetShowObjectPredicate();
        } else {
            String nameLower = name.toLowerCase(Locale.ROOT);
            String idLower = id.toLowerCase(Locale.ROOT);
            options.setShowObjectPredicate(p -> matches(p, nameLower, idLower));
        }
        for (QuPathViewer viewer : qupath.getAllViewers())
            viewer.repaint();
    }

    /**
     * Returns true if the object should be shown.
     * Only annotations are filtered; detections, cells and TMA cores are always
     * shown.
     */
    private static boolean matches(PathObject pathObject, String nameLower, String idLower) {
        if (!pathObject.isAnnotation())
            return true;
        if (!nameLower.isEmpty()) {
            String objectName = pathObject.getName();
            if (objectName == null || !objectName.toLowerCase(Locale.ROOT).contains(nameLower))
                return false;
        }
        if (!idLower.isEmpty()) {
            String objectId = pathObject.getID().toString().toLowerCase(Locale.ROOT);
            if (!objectId.contains(idLower))
                return false;
        }
        return true;
    }
}
