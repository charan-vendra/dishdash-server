package in.dishdash.notification.message;

public interface EmailSender {
    void send(String to, String subject, String text);
}
