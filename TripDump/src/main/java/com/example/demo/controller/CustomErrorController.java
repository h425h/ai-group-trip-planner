package com.example.demo.controller;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import java.util.Map;

@Controller
public class CustomErrorController implements ErrorController {

    @RequestMapping("/error")
    @ResponseBody
    public ResponseEntity<?> handleError(HttpServletRequest request) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        int code = status != null ? Integer.parseInt(status.toString()) : 500;

        String title = switch (code) {
            case 404 -> "Page not found";
            case 403 -> "Access denied";
            case 500 -> "Something went wrong";
            default -> "Error " + code;
        };

        String message = switch (code) {
            case 404 -> "The page you're looking for doesn't exist or has been moved.";
            case 403 -> "You don't have permission to access this page.";
            case 500 -> "We hit an unexpected error. Try refreshing or heading back to the homepage.";
            default -> "An unexpected error occurred.";
        };

        Object originalUriObj = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        String originalUri = originalUriObj != null ? originalUriObj.toString() : "";
        String acceptHeader = request.getHeader("Accept");

        if (originalUri.startsWith("/api") || (acceptHeader != null && acceptHeader.contains("application/json"))) {
            return ResponseEntity.status(code).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("error", message, "status", code));
        }

        String html = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>%s | TripDump</title>
                <link rel="preconnect" href="https://fonts.googleapis.com">
                <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
                <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800&display=swap">
                <style>
                    * { margin: 0; padding: 0; box-sizing: border-box; }
                    body {
                        font-family: 'Inter', system-ui, -apple-system, sans-serif;
                        min-height: 100vh;
                        display: flex;
                        flex-direction: column;
                        align-items: center;
                        justify-content: center;
                        background: #fdfcf9;
                        color: #1a1b1a;
                        text-align: center;
                        padding: 20px;
                        -webkit-font-smoothing: antialiased;
                    }
                    .brand {
                        display: flex;
                        align-items: center;
                        gap: 10px;
                        font-weight: 800;
                        font-size: 18px;
                        margin-bottom: 48px;
                    }
                    .logo {
                        width: 40px; height: 40px;
                        border-radius: 12px;
                        background: linear-gradient(135deg, #ff6e4a, #ff9d5c);
                        color: #fff;
                        display: grid;
                        place-items: center;
                        font-size: 20px;
                        box-shadow: 0 4px 12px rgba(255, 110, 74, 0.25);
                    }
                    .error-container {
                        max-width: 420px;
                        background: #fff;
                        border: 1.5px solid #e8e3da;
                        border-radius: 20px;
                        padding: 48px 40px;
                        box-shadow: 0 4px 20px rgba(0,0,0,0.04);
                    }
                    .error-code {
                        font-size: 96px;
                        font-weight: 800;
                        line-height: 1;
                        letter-spacing: -0.04em;
                        background: linear-gradient(135deg, #ff6e4a, #ff9d5c);
                        -webkit-background-clip: text;
                        -webkit-text-fill-color: transparent;
                        margin-bottom: 12px;
                    }
                    h1 { font-size: 24px; font-weight: 700; margin-bottom: 8px; color: #1a1b1a; }
                    p { font-size: 15px; color: #73716a; line-height: 1.6; margin-bottom: 28px; }
                    .btn {
                        display: inline-block;
                        padding: 14px 32px;
                        background: linear-gradient(135deg, #ff6e4a, #ff9d5c);
                        color: #fff;
                        text-decoration: none;
                        border-radius: 12px;
                        font-weight: 600;
                        font-size: 15px;
                        transition: transform 0.2s, box-shadow 0.2s;
                    }
                    .btn:hover { transform: translateY(-2px); box-shadow: 0 8px 20px rgba(255, 110, 74, 0.25); }
                </style>
            </head>
            <body>
                <div class="brand"><span class="logo">&#10022;</span>TripDump</div>
                <div class="error-container">
                    <div class="error-code">%d</div>
                    <h1>%s</h1>
                    <p>%s</p>
                    <a href="/" class="btn">Back to TripDump</a>
                </div>
            </body>
            </html>
            """.formatted(title, code, title, message);

        return ResponseEntity.status(code).contentType(MediaType.TEXT_HTML).body(html);
    }
}
