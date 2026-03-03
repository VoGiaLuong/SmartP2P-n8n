package com.p2p.ui;

import com.p2p.service.P2PService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;

/**
 * JavaFX Main Application
 */
public class MainApplication extends Application {
    private static final Logger logger = LogManager.getLogger(MainApplication.class);
    private static P2PService p2pService;
    private static Stage primaryStage;

    @Override
    public void start(Stage stage) throws IOException {
        primaryStage = stage;
        
        // Initialize P2P Service
        try {
            p2pService = new P2PService();
            p2pService.initialize();
        } catch (IOException e) {
            logger.error("Failed to initialize P2P Service", e);
            throw e;
        }

        // Load FXML
        FXMLLoader fxmlLoader = new FXMLLoader(MainApplication.class.getResource("/fxml/MainWindow.fxml"));
        Scene scene = new Scene(fxmlLoader.load(), 1200, 800);
        
        // Set controller reference to service
        MainController controller = fxmlLoader.getController();
        controller.setP2PService(p2pService);
        controller.initialize();

        stage.setTitle("P2P File Sharing System");
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> {
            if (p2pService != null) {
                p2pService.shutdown();
            }
            System.exit(0);
        });
        stage.show();
        
        logger.info("JavaFX Application started");
    }

    public static P2PService getP2PService() {
        return p2pService;
    }

    public static Stage getPrimaryStage() {
        return primaryStage;
    }

    public static void main(String[] args) {
        launch();
    }
}

