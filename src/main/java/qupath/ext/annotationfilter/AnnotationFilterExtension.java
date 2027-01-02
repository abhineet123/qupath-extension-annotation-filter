package qupath.ext.annotationfilter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import javafx.application.Platform;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.event.ActionEvent;

import qupath.lib.common.Version;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.UserDirectoryManager;
import qupath.lib.gui.extensions.QuPathExtension;
import qupath.lib.gui.prefs.PathPrefs;
import qupath.lib.gui.viewer.OverlayOptions;
import qupath.lib.gui.viewer.QuPathViewer;
import qupath.lib.objects.PathObject;

/**
 * Adds a toolbar button that hides all annotations not matching the name terms
 * and/or ID.
 */
public class AnnotationFilterExtension implements QuPathExtension {

    private static final int ICON_SIZE = 16;
    // Position in the toolbar: 0 = very first item
    private static final int TOOLBAR_INDEX = 0;
    private static final int FIELDS_PER_GROUP = 3;
    // Read from QuPath's user directory; one menu item per line
    private static final String MENU_ITEMS_FILE = "filter_annotations.txt";

    private boolean isInstalled = false;

    // Contents of the six name fields, stored in QuPath's preferences
    private final StringProperty[] andPrefs = createPrefs("annotationFilter.and");
    private final StringProperty[] orPrefs = createPrefs("annotationFilter.or");

    // The ID is only remembered until QuPath is closed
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
        return "Hide annotations that don't match the given name terms or ID";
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
        // Re-read the file each time, so edits are picked up without restarting QuPath
        List<String> menuItems = loadMenuItems();
        List<ComboBox<String>> andCombos = createCombos(andPrefs, menuItems);
        List<ComboBox<String>> orCombos = createCombos(orPrefs, menuItems);
        TextField idField = new TextField(lastId);
        idField.setPromptText("Full or partial object ID");

        Label andTitle = new Label("AND");
        andTitle.setStyle("-fx-font-weight: bold;");
        andTitle.setTooltip(new Tooltip("The name must contain all of these"));
        Label orTitle = new Label("OR");
        orTitle.setStyle("-fx-font-weight: bold;");
        orTitle.setTooltip(new Tooltip("The name must contain at least one of these"));

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(10));
        ColumnConstraints leftColumn = new ColumnConstraints();
        leftColumn.setPercentWidth(50);
        ColumnConstraints rightColumn = new ColumnConstraints();
        rightColumn.setPercentWidth(50);
        grid.getColumnConstraints().addAll(leftColumn, rightColumn);

        grid.add(new Label("Name contains:"), 0, 0, 2, 1);
        grid.add(andTitle, 0, 1);
        grid.add(orTitle, 1, 1);
        GridPane.setHalignment(andTitle, HPos.CENTER);
        GridPane.setHalignment(orTitle, HPos.CENTER);
        // Add one whole column at a time so Tab moves down AND, then down OR
        for (int i = 0; i < FIELDS_PER_GROUP; i++)
            grid.add(andCombos.get(i), 0, i + 2);
        for (int i = 0; i < FIELDS_PER_GROUP; i++)
            grid.add(orCombos.get(i), 1, i + 2);

        int nextRow = FIELDS_PER_GROUP + 2;
        grid.add(new Separator(), 0, nextRow, 2, 1);
        grid.add(new Label("ID:"), 0, nextRow + 1, 2, 1);
        grid.add(idField, 0, nextRow + 2, 2, 1);

        ButtonType applyType = new ButtonType("Apply", ButtonBar.ButtonData.OK_DONE);
        ButtonType showAllType = new ButtonType("Show all", ButtonBar.ButtonData.LEFT);
        ButtonType clearAllType = new ButtonType("Clear all", ButtonBar.ButtonData.LEFT);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(qupath.getStage());
        dialog.setTitle("Filter annotations");
        dialog.setHeaderText("Annotations that don't match are hidden.\nEmpty fields are ignored.");
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(applyType, showAllType, clearAllType, ButtonType.CANCEL);

        // "Clear all" empties the fields but keeps the dialog open
        dialog.getDialogPane().lookupButton(clearAllType).addEventFilter(ActionEvent.ACTION, event -> {
            clearCombos(andCombos);
            clearCombos(orCombos);
            idField.clear();
            event.consume();
        });

        Platform.runLater(() -> andCombos.get(0).requestFocus());

        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isEmpty() || result.get() == ButtonType.CANCEL)
            return;

        // "Apply" and "Show all" both keep whatever is currently in the fields
        saveCombos(andCombos, andPrefs);
        saveCombos(orCombos, orPrefs);
        lastId = clean(idField.getText());

        if (result.get() == showAllType) {
            // Remove the filter without touching the fields
            applyFilter(qupath, new String[0], new String[0], "");
        } else {
            applyFilter(qupath, readPrefs(andPrefs), readPrefs(orPrefs), lastId);
        }
    }

    private static void clearCombos(List<ComboBox<String>> combos) {
        for (ComboBox<String> combo : combos) {
            combo.setValue("");
            // Also clear typed text that hasn't been committed to the value yet
            combo.getEditor().setText("");
        }
    }

    /**
     * Reads the drop-down items from filter_annotations.txt in QuPath's user
     * directory.
     * Returns an empty list if the file is missing or can't be read.
     */
    private static List<String> loadMenuItems() {
        Path userPath = UserDirectoryManager.getInstance().getUserPath();
        if (userPath == null)
            return List.of();
        Path file = userPath.resolve(MENU_ITEMS_FILE);
        if (!Files.isRegularFile(file))
            return List.of();
        try {
            Set<String> items = new LinkedHashSet<>();
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                // Drop the byte-order mark some Windows editors put at the start of a file
                if (line.startsWith("\uFEFF"))
                    line = line.substring(1);
                String item = line.strip();
                if (!item.isEmpty())
                    items.add(item);
            }
            return List.copyOf(items);
        } catch (IOException e) {
            return List.of();
        }
    }

    private static StringProperty[] createPrefs(String prefix) {
        StringProperty[] prefs = new StringProperty[FIELDS_PER_GROUP];
        for (int i = 0; i < FIELDS_PER_GROUP; i++)
            prefs[i] = PathPrefs.createPersistentPreference(prefix + (i + 1), "");
        return prefs;
    }

    private static List<ComboBox<String>> createCombos(StringProperty[] prefs, List<String> menuItems) {
        List<ComboBox<String>> combos = new ArrayList<>();
        for (StringProperty pref : prefs) {
            ComboBox<String> combo = new ComboBox<>(FXCollections.observableArrayList(menuItems));
            combo.setEditable(true);
            combo.setPrefWidth(200);
            combo.setMaxWidth(Double.MAX_VALUE);
            combo.setValue(clean(pref.get()));
            combos.add(combo);
        }
        return combos;
    }

    private static void saveCombos(List<ComboBox<String>> combos, StringProperty[] prefs) {
        // Read the editor text: typed text isn't committed to getValue() until Enter or
        // focus loss
        for (int i = 0; i < prefs.length; i++)
            prefs[i].set(clean(combos.get(i).getEditor().getText()));
    }

    private static String[] readPrefs(StringProperty[] prefs) {
        String[] values = new String[prefs.length];
        for (int i = 0; i < prefs.length; i++)
            values[i] = clean(prefs[i].get());
        return values;
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    /** Drops empty entries and lower-cases the rest. */
    private static List<String> toSearchTerms(String[] values) {
        List<String> terms = new ArrayList<>();
        for (String value : values) {
            if (!value.isEmpty())
                terms.add(value.toLowerCase(Locale.ROOT));
        }
        return List.copyOf(terms);
    }

    private static void applyFilter(QuPathGUI qupath, String[] andValues, String[] orValues, String id) {
        List<String> andTerms = toSearchTerms(andValues);
        List<String> orTerms = toSearchTerms(orValues);
        String idLower = id.toLowerCase(Locale.ROOT);

        OverlayOptions options = qupath.getOverlayOptions();
        if (andTerms.isEmpty() && orTerms.isEmpty() && idLower.isEmpty())
            options.resetShowObjectPredicate();
        else
            options.setShowObjectPredicate(p -> matches(p, andTerms, orTerms, idLower));

        for (QuPathViewer viewer : qupath.getAllViewers())
            viewer.repaint();
    }

    /**
     * Returns true if the object should be shown.
     * Only annotations are filtered; detections, cells and TMA cores are always
     * shown.
     */
    private static boolean matches(PathObject pathObject, List<String> andTerms, List<String> orTerms, String idLower) {
        if (!pathObject.isAnnotation())
            return true;

        if (!andTerms.isEmpty() || !orTerms.isEmpty()) {
            String name = pathObject.getName();
            if (name == null)
                return false;
            String nameLower = name.toLowerCase(Locale.ROOT);

            // AND group: every term must be present
            for (String term : andTerms) {
                if (!nameLower.contains(term))
                    return false;
            }

            // OR group: at least one term must be present
            if (!orTerms.isEmpty()) {
                boolean anyMatch = false;
                for (String term : orTerms) {
                    if (nameLower.contains(term)) {
                        anyMatch = true;
                        break;
                    }
                }
                if (!anyMatch)
                    return false;
            }
        }

        if (!idLower.isEmpty()) {
            String objectId = pathObject.getID().toString().toLowerCase(Locale.ROOT);
            if (!objectId.contains(idLower))
                return false;
        }
        return true;
    }
}