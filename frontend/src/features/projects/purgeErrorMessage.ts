export function purgeErrorMessage(error: Error & { code?: string }) {
  switch (error.code) {
    case 'PROJECT_PURGE_EXTERNAL_REFERENCE':
      return 'Deletion was rolled back because another resource still references this project. Resolve that dependency before retrying.';
    case 'PROJECT_PURGE_DEPENDENCY_FAILURE':
      return 'Deletion was rolled back because a database dependency prevented deletion. Report this with the request ID.';
    case 'PROJECT_PURGE_DATABASE_FAILURE':
      return 'Deletion was rolled back because the database operation failed. Retry or report this with the request ID.';
    default:
      return error.message;
  }
}
