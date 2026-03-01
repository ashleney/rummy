module cz.cvut.fel.rummydev.rummy_semproj {
    requires javafx.controls;
    requires javafx.fxml;

    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.bootstrapfx.core;
    requires com.almasb.fxgl.all;
    requires com.fasterxml.jackson.databind;

    opens cz.cvut.fel.rummydev.rummy_semproj to javafx.fxml;
    exports cz.cvut.fel.rummydev.rummy_semproj;
}