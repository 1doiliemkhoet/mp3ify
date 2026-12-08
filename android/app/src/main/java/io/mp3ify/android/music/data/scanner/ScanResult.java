package io.mp3ify.android.music.data.scanner;
public final class ScanResult {
 public final boolean complete,permissionDenied; public final int tracksFound,tracksRemoved; public final String error;
 public ScanResult(boolean complete,boolean permissionDenied,int tracksFound,int tracksRemoved,String error){
  this.complete=complete;this.permissionDenied=permissionDenied;this.tracksFound=tracksFound;this.tracksRemoved=tracksRemoved;this.error=error;
 }
}