package stayhub.ui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import stayhub.model.*;
import stayhub.service.SearchService;

/** Hotel search and hotel details (Figures 17.2 and 17.3, UC-05 and UC-06). */
public class SearchUI {
    private final SearchService searchService;
    private final BookingUI bookingUI;
    private final AppWindow window;

    private Node searchPage;                             // kept, so that the user returns to the same input and results
    private TextField city, minPrice, maxPrice;
    private DatePicker checkIn, checkOut;
    private Spinner<Integer> guests;
    private ComboBox<String> stars, sortBy;
    private final Map<Long, CheckBox> amenities = new LinkedHashMap<>();
    private VBox results;
    private Label message;                               // the error text of the page that is shown
    private Label searchMessage;                         // the error text of the search page
    private SearchCriteria criteria;                     // of the results that are shown

    public SearchUI(SearchService searchService, BookingUI bookingUI, AppWindow window) {
        this.searchService = searchService; this.bookingUI = bookingUI; this.window = window;
    }

    // ---------------------------------------------------------------- views
    public void showSearchPage() {
        if (searchPage == null) searchPage = buildSearchPage();
        else if (criteria != null) search();             // the rooms may have been booked in the meantime
        window.show(searchPage);
    }

    private Node buildSearchPage() {
        city = new TextField("Cairo");
        checkIn = new DatePicker(LocalDate.now().plusDays(1));
        checkOut = new DatePicker(LocalDate.now().plusDays(3));
        guests = new Spinner<>(1, 20, 2);
        minPrice = new TextField(); maxPrice = new TextField();
        stars = choice("Any", "3 or more", "4 or more", "5");
        sortBy = choice("Price", "Star rating");
        for (Amenity amenity : searchService.findAmenities(0)) amenities.put(amenity.getId(), new CheckBox(amenity.getName()));
        city.setOnAction(event -> search());
        Button button = Ui.button("Search", this::search);
        button.getStyleClass().add("primary");
        FlowPane stay = new FlowPane(16, 10, field("City", city, 200), field("Check-in", checkIn, 150), field("Check-out", checkOut, 150), field("Guests", guests, 90));
        FlowPane filters = new FlowPane(16, 10, field("Lowest price per night", minPrice, 150), field("Highest price per night", maxPrice, 150), field("Stars", stars, 120), field("Sort by", sortBy, 130), button);
        filters.setRowValignment(javafx.geometry.VPos.BOTTOM);
        FlowPane amenityBoxes = new FlowPane(16, 8);
        amenityBoxes.getChildren().addAll(amenities.values());
        message = Ui.label("");
        Form.hide(message);
        VBox input = new VBox(14, stay, filters, amenityBoxes, message);
        input.getStyleClass().addAll("card", "wide");
        results = new VBox(16);
        results.getStyleClass().add("wide");
        searchMessage = message;
        return Ui.page("Find a hotel", input, results);
    }

    private static ComboBox<String> choice(String... texts) {
        ComboBox<String> box = new ComboBox<>();
        box.getItems().addAll(texts);
        box.getSelectionModel().select(0);
        return box;
    }

    private static VBox field(String caption, Region input, double width) {
        input.setPrefWidth(width);
        Label label = new Label(caption);
        label.setLabelFor(input);
        return new VBox(4, label, input);
    }

    public void showResults(List<Hotel> hotels) {
        results.getChildren().clear();
        results.getChildren().add(Ui.label(hotels.isEmpty() ? "No hotel matches this search. Try other dates or fewer filters." : Ui.count(hotels.size(), "hotel") + " found", "card-title"));
        for (Hotel hotel : hotels) {
            VBox text = new VBox(4, Ui.label(hotel.getName() + "  " + Ui.stars(hotel.getStarRating()), "card-title"), Ui.label(hotel.getAddress(), "hint"),
                    Ui.label(hotel.getDescription()), Ui.label(amenitiesOf(hotel), "hint"));
            HBox.setHgrow(text, Priority.ALWAYS);
            List<RoomType> types = searchService.findRoomTypes(hotel.getId(), criteria.range());
            Button details = Ui.button("See rooms", () -> selectHotel(hotel.getId()));
            details.getStyleClass().add("primary");
            VBox price = new VBox(10, Ui.label(types.isEmpty() ? "" : "From " + Ui.money(types.get(0).getBasePrice()), "total"), details);
            price.setAlignment(Pos.CENTER_RIGHT);
            price.setMinWidth(190);
            HBox card = new HBox(16, text, price);
            card.getStyleClass().addAll("card", "wide");
            results.getChildren().add(card);
        }
    }

    private String amenitiesOf(Hotel hotel) { return searchService.findAmenities(hotel.getId()).stream().map(Amenity::getName).collect(Collectors.joining(", ")); }

    public void showHotelDetails(Hotel hotel) {
        message = Ui.label("");
        Form.hide(message);
        TextField promotion = new TextField(), requests = new TextField();
        promotion.setPromptText("Optional");
        requests.setPromptText("Optional, for example a quiet room");

        VBox rooms = Ui.card("Rooms for " + Ui.stay(criteria.range()) + ", " + Ui.count(criteria.guestCount(), "guest"));
        for (RoomType type : searchService.findRoomTypes(hotel.getId(), criteria.range())) rooms.getChildren().add(roomRow(hotel, type, promotion, requests));
        rooms.getChildren().add(new HBox(16, field("Promotion code", promotion, 160), field("Special requests", requests, 340)));
        rooms.getChildren().add(message);
        rooms.getStyleClass().add("main");

        VBox about = Ui.card(Ui.stars(hotel.getStarRating()) + "  " + hotel.getAddress(), Ui.label(hotel.getDescription()),
                Ui.label("Amenities", "caption"), Ui.label(amenitiesOf(hotel)), Ui.label("Cancellation policy", "caption"), Ui.label(Ui.policy(hotel.getPolicy())));
        about.getStyleClass().add("side");

        List<Review> reviews = searchService.findReviews(hotel.getId());
        String average = reviews.isEmpty() ? "" : String.format(java.util.Locale.ENGLISH, " (average %.1f of 5)", reviews.stream().mapToInt(Review::getRating).average().orElse(0));
        VBox reviewCard = Ui.card("Reviews" + average);
        if (reviews.isEmpty()) reviewCard.getChildren().add(new Label("This hotel has no reviews yet."));
        for (Review review : reviews) {
            reviewCard.getChildren().add(Ui.label(Ui.stars(review.getRating()) + "  " + (review.getComment() == null ? "" : review.getComment())));
            if (review.getManagerReply() != null) reviewCard.getChildren().add(Ui.label("Reply of the hotel: " + review.getManagerReply(), "hint"));
        }
        reviewCard.getStyleClass().add("wide");
        window.show(Ui.page(hotel.getName(), Ui.button("Back to the results", this::showSearchPage), Ui.row(rooms, about), reviewCard));
    }

    private Node roomRow(Hotel hotel, RoomType type, TextField promotion, TextField requests) {
        int free = searchService.countFreeRooms(type, criteria.range());
        VBox text = new VBox(2, Ui.label(type.getName(), "caption"), Ui.label("Up to " + Ui.count(type.getCapacity(), "guest") + " per room, " + (free == 0 ? "fully booked" : free + " free"), "hint"));
        HBox.setHgrow(text, Priority.ALWAYS);
        Label price = new Label(Ui.money(type.getBasePrice()) + " per night");
        Spinner<Integer> quantity = new Spinner<>(1, Math.max(1, free), 1);
        quantity.setPrefWidth(70);
        quantity.setAccessibleText("Number of " + type.getName() + " rooms");
        Button book = Ui.button("Book", () -> book(hotel, type, quantity.getValue(), promotion.getText(), requests.getText()));
        book.getStyleClass().add("primary");
        boolean possible = free > 0 && (window.getUser() == null || window.getUser().may(Permission.BOOKING));
        quantity.setDisable(!possible); book.setDisable(!possible);
        HBox row = new HBox(12, text, price, quantity, book);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("line");
        return row;
    }

    /** Shows the message on the page that is open. */
    public void showError(String text) { Form.show(message, text, "error"); }

    // ---------------------------------------------------------------- user events
    public void search() {
        message = searchMessage;
        Form.hide(message);
        try {
            List<Long> selected = new ArrayList<>();
            amenities.forEach((id, box) -> { if (box.isSelected()) selected.add(id); });
            SearchCriteria input = new SearchCriteria(city.getText(), new DateRange(checkIn.getValue(), checkOut.getValue()), guests.getValue(), Ui.price(minPrice), Ui.price(maxPrice),
                    new int[] { 0, 3, 4, 5 }[stars.getSelectionModel().getSelectedIndex()], selected, sortBy.getSelectionModel().getSelectedIndex() == 0 ? "price" : "rating");
            List<Hotel> found = searchService.searchHotels(input);
            criteria = input;
            showResults(found);
        } catch (RuntimeException exception) {
            results.getChildren().clear();
            showError(AppWindow.messageOf(exception));
        }
    }

    public void selectHotel(long hotelId) {
        Hotel hotel = searchService.getHotelDetails(hotelId);
        if (hotel == null) showError("This hotel is no longer open for booking.");
        else showHotelDetails(hotel);
    }

    private void book(Hotel hotel, RoomType type, int quantity, String promotionCode, String specialRequests) {
        if (window.getUser() == null) { window.logInFirst(() -> selectHotel(hotel.getId())); return; }
        Form.hide(message);
        try {
            bookingUI.selectRooms(new BookingRequest(window.getUser().getId(), hotel.getId(), type.getId(), quantity, criteria.range(), criteria.guestCount(),
                    promotionCode.isBlank() ? null : promotionCode.trim(), specialRequests.isBlank() ? null : specialRequests.trim()));
        } catch (RuntimeException exception) { showError(AppWindow.messageOf(exception)); }
    }
}
