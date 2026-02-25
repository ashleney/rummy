module cz.cvut.fel.rummydev.rummy_semproj {
    requires javafx.controls;
    requires javafx.fxml;


    opens cz.cvut.fel.rummydev.rummy_semproj to javafx.fxml;
    exports cz.cvut.fel.rummydev.rummy_semproj;
}