/** For a link to storage that sends the file as an attachment: the page stays where it is. */
export function startDownload(url: string) {
  const link = document.createElement("a");
  link.href = url;
  link.download = "";
  link.click();
}
