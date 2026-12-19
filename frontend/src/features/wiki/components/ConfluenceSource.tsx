/** How 11.1 and 11.2 mark a Confluence document (AC-009.19). */
import { StatusTag } from '@/shared/ui';

type Source = { source: 'UPLOAD' | 'CONFLUENCE'; notAtSource: boolean };

export function ConfluenceTags({ document }: { document: Source }) {
  if (document.source !== 'CONFLUENCE') return null;
  return (
    <>
      <StatusTag status="CONFLUENCE" />
      {document.notAtSource && <StatusTag status="NOT_AT_SOURCE" />}
    </>
  );
}

export function OpenInConfluence({ url }: { url: string }) {
  return (
    <a href={url} target="_blank" rel="noopener noreferrer">
      Open in Confluence
    </a>
  );
}
