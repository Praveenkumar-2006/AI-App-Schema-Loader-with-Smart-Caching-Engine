export default function ErrorMessage({ message, onDismiss }) {
  if (!message) {
    return null;
  }

  return (
    <div
      className="flex items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800 dark:border-red-900 dark:bg-red-950/60 dark:text-red-300"
      role="alert"
    >
      <div>
        <span className="font-semibold">Error: </span>
        <span>{message}</span>
      </div>
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          className="text-xs font-medium text-red-700 hover:text-red-900 dark:text-red-300 dark:hover:text-red-100"
        >
          Dismiss
        </button>
      )}
    </div>
  );
}
