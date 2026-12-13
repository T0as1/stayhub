package stayhub.ui;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;
import stayhub.model.CancellationPolicy;
import stayhub.model.DateRange;
import stayhub.model.Invoice;
import stayhub.model.InvoiceLine;
import stayhub.model.Report;

/** Page parts and text formats that the screens share. */
final class Ui {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private Ui() { }

    // ---------------------------------------------------------------- page parts
    static VBox page(String title, Node... content) {
        VBox page = new VBox(24, label(title, "page-title"));
        page.getChildren().addAll(content);
        page.getStyleClass().add("page");
        page.setAlignment(Pos.TOP_CENTER);
        return page;
    }

    static HBox row(Node... cards) {
        HBox row = new HBox(24, cards);
        row.setAlignment(Pos.TOP_CENTER);
        return row;
    }

    static VBox card(String title, Node... content) {
        VBox card = new VBox(8, label(title, "card-title"));
        card.getChildren().addAll(content);
        card.getStyleClass().add("card");
        return card;
    }

    static Label label(String text, String... styles) {
        Label label = new Label(text);
        label.getStyleClass().addAll(styles);
        label.setWrapText(true);
        return label;
    }

    static Button button(String text, Runnable action) {
        Button button = new Button(text);
        button.setOnAction(event -> action.run());
        return button;
    }

    static <T> TableColumn<T, String> column(String title, double width, Function<T, String> text) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new SimpleStringProperty(text.apply(cell.getValue())));
        column.setPrefWidth(width);
        column.setSortable(false);
        return column;
    }

    /** A list to choose one object from. The first one is selected. */
    static <T> ComboBox<T> choice(List<T> values, Function<T, String> text) {
        ComboBox<T> box = new ComboBox<>();
        box.setConverter(new StringConverter<>() {
            @Override public String toString(T value) { return value == null ? "" : text.apply(value); }
            @Override public T fromString(String input) { return null; }
        });
        box.getItems().addAll(values);
        box.getSelectionModel().selectFirst();
        return box;
    }

    static Label title(String text) { return label(text, "card-title"); }

    @SafeVarargs static <T> TableView<T> table(List<T> rows, String empty, double height, Consumer<T> selected, TableColumn<T, String>... columns) {
        TableView<T> table = new TableView<>();
        table.getColumns().addAll(List.of(columns));
        table.getItems().addAll(rows);
        table.setPlaceholder(new Label(empty));
        table.setPrefWidth(640); table.setMinWidth(640); table.setPrefHeight(height);
        table.getSelectionModel().selectedItemProperty().addListener((property, before, row) -> { if (row != null) selected.accept(row); });
        return table;
    }

    /** The days that a user enters are both included, and the end of a DateRange is not. */
    static DateRange period(LocalDate first, LocalDate last) {
        if (first == null || last == null) throw new IllegalArgumentException("Choose the first and the last day");
        if (last.isBefore(first)) throw new IllegalArgumentException("The last day must not be before the first day");
        return new DateRange(first, last.plusDays(1));
    }

    static String state(boolean active) { return active ? "Active" : "Inactive"; }

    static String percent(double share) { return String.format(Locale.ENGLISH, "%.1f %%", share * 100); }

    /** The figures of a report (UC-29 and UC-35). */
    static HBox figures(Report report) {
        HBox figures = new HBox(12, figure("Occupancy", percent(report.occupancyRate()), "of the room nights"), figure("Revenue", money(report.revenue()), "charges minus refunds"),
                figure("Commission", money(report.commission()), "of the price without tax"), figure("Reservations", String.valueOf(report.reservationCount()), "arrivals in the period"),
                figure("Cancelled", String.valueOf(report.cancelledCount()), percent(report.cancellationRate()) + " of the reservations"));
        figures.setAlignment(Pos.TOP_CENTER);
        return figures;
    }

    static VBox figure(String caption, String value, String hint) {
        VBox box = new VBox(4, label(caption, "caption"), label(value, "card-title"), label(hint, "hint"));
        box.getStyleClass().addAll("card", "figure");
        return box;
    }

    /** A bar for each value with the value at its end. All bars start at zero. The full width stands for the given value, or for the longest bar if it is 0. */
    static VBox bars(String title, Map<String, Double> values, double full, Function<Double, String> text) {
        VBox chart = card(title);
        double highest = full > 0 ? full : values.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        if (values.isEmpty()) chart.getChildren().add(label("No data in this period", "hint"));
        values.forEach((name, value) -> {
            Label caption = label(name);
            caption.setPrefWidth(130); caption.setMinWidth(130);
            Region bar = new Region();
            bar.getStyleClass().add("bar-mark");
            double width = highest == 0 ? 0 : 150 * value / highest;
            bar.setMinSize(width, 18); bar.setMaxSize(width, 18);
            HBox line = new HBox(8, caption, bar, new Label(text.apply(value)));
            line.setAlignment(Pos.CENTER_LEFT);
            Tooltip.install(line, new Tooltip(name + ": " + text.apply(value)));
            chart.getChildren().add(line);
        });
        return chart;
    }

    /** Asks for a file and writes the report into it. Returns the text to show, or null if the user chose no file. */
    static String exportReport(Report report, Window owner) {
        FileChooser chooser = new FileChooser();
        chooser.setInitialFileName("report-" + report.from() + "-to-" + report.to() + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV file", "*.csv"));
        File file = chooser.showSaveDialog(owner);
        return file == null ? null : write(report, file);
    }

    static String write(Report report, File file) {
        try { Files.write(file.toPath(), report.export("csv")); }
        catch (IOException exception) { throw new IllegalStateException("The file could not be written. Choose another folder."); }
        return "The report is saved in " + file.getName() + ".";
    }

    /** The lines, the tax and the total of an invoice. */
    static GridPane invoice(Invoice invoice) { return amounts(invoice, "Total"); }

    /** A final bill: its payments are negative lines, so its total is the balance. */
    static GridPane bill(Invoice bill) { return amounts(bill, "Balance due"); }

    private static GridPane amounts(Invoice invoice, String totalCaption) {
        GridPane grid = new GridPane();
        grid.setHgap(16); grid.setVgap(6);
        ColumnConstraints text = new ColumnConstraints(), amount = new ColumnConstraints();
        text.setHgrow(Priority.ALWAYS); text.setFillWidth(true);
        amount.setHalignment(HPos.RIGHT); amount.setMinWidth(120);
        grid.getColumnConstraints().addAll(text, amount);
        int row = 0;
        for (InvoiceLine line : invoice.getLines()) if (!isPayment(line)) addLine(grid, row++, line);
        grid.addRow(row++, new Label("Tax"), new Label(money(invoice.getTaxAmount())));
        for (InvoiceLine line : invoice.getLines()) if (isPayment(line)) addLine(grid, row++, line);
        grid.addRow(row, label(totalCaption, "total"), label(money(invoice.getTotal()), "total"));
        return grid;
    }

    /** Payments and refunds are shown after the tax. */
    private static boolean isPayment(InvoiceLine line) { return line.isRefund() || line.getDescription().startsWith("Paid on ") || line.getDescription().startsWith("Refunded on "); }

    private static void addLine(GridPane grid, int row, InvoiceLine line) { grid.addRow(row, label(line.getDescription()), new Label(money(line.getAmount()))); }

    // ---------------------------------------------------------------- text formats
    static String money(BigDecimal amount) { return String.format(Locale.ENGLISH, "EGP %,.2f", amount); }

    /** The amount in a field, or null if the field is empty. */
    static BigDecimal price(TextField field) {
        String text = field.getText().trim().replace(",", "");
        if (text.isEmpty()) return null;
        if (!text.matches("\\d{1,9}(\\.\\d{1,2})?")) throw new IllegalArgumentException("A price must be a number, for example 1500");
        return new BigDecimal(text);
    }

    static String date(LocalDate date) { return DATE.format(date); }

    static String stay(DateRange range) { return date(range.checkIn()) + " to " + date(range.checkOut()) + " (" + count(range.nights(), "night") + ")"; }

    static String count(int number, String noun) { return number + " " + noun + (number == 1 ? "" : "s"); }

    static String stars(int number) { return "★".repeat(number) + "☆".repeat(Math.max(0, 5 - number)); }

    /** CHECKED_IN becomes "Checked in". */
    static String text(Enum<?> value) {
        String name = value.name().replace('_', ' ').toLowerCase(Locale.ENGLISH);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    static String policy(CancellationPolicy policy) {
        if (policy.type().equals("NON_REFUNDABLE")) return "Non-refundable: nothing is returned after a cancellation.";
        return "Free cancellation until " + policy.getFreeCancellationHours() + " hours before check-in (" + CancellationPolicy.CHECK_IN_HOUR + ":00). After that the hotel keeps "
                + policy.getPenaltyPercent().stripTrailingZeros().toPlainString() + " percent of the price.";
    }
}
