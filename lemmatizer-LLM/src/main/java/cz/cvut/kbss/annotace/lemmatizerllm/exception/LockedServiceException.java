package cz.cvut.kbss.annotace.lemmatizerllm.exception;

public class LockedServiceException extends RuntimeException {
    public LockedServiceException() {
        super("Illegal attempt to call service under lock.");
    }
}
