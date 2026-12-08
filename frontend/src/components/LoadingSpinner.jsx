export default function LoadingSpinner({ label = 'Loading...' }) {
  return (
    <div className="inline-flex items-center gap-2 text-sm text-slate-600 dark:text-slate-300" role="status">
      <span className="h-4 w-4 animate-spin rounded-full border-2 border-indigo-600 border-t-transparent dark:border-indigo-400" />
      <span>{label}</span>
    </div>
  );
}
