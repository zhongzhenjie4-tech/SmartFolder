package exception;

// 自定义受检异常：让调用者明确处理不符合要求的目标目录。
public class InvalidFolderException extends Exception {
    private static final long serialVersionUID = 1L;

    public InvalidFolderException(String message) {
        super(message);
    }

    public InvalidFolderException(String message, Throwable cause) {
        super(message, cause);
    }
}
