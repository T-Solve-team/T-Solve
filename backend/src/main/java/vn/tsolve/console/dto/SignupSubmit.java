package vn.tsolve.console.dto;

/** No bean validation here: the service counts code points after trimming, and a dead token must be a 401 first. */
public record SignupSubmit(String companyName, String siteName) {}
