module cz.cvut.fel.rummydev.rummy_semproj {
    requires transitive javafx.graphics;
    requires javafx.controls;
    requires javafx.fxml;

    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.bootstrapfx.core;
    requires com.almasb.fxgl.all;
    requires com.fasterxml.jackson.databind;
    requires static org.jetbrains.annotations;
    
    exports cz.cvut.fel.rummydev.rummy.core;
    exports cz.cvut.fel.rummydev.rummy.core.meld;
    exports cz.cvut.fel.rummydev.rummy.gui;
    exports cz.cvut.fel.rummydev.rummy.net;
    opens cz.cvut.fel.rummydev.rummy.gui to javafx.fxml;
}