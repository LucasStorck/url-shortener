# Frontend

React 19 + TypeScript + Vite single-page app: a form to shorten a URL (with an optional expiration in days) and a card with the short link and a copy button.

- **Styling:** Tailwind CSS with [neobrutalism.dev](https://www.neobrutalism.dev/) components, which are copied into `src/components/ui/` (shadcn style) and can be edited by hand. The theme variables (paper, ink and accent colors, hard shadow) are in `src/index.css`.
- **API calls:** all of them live in `src/services/urlService.ts`; the types in `src/types/urls.ts` mirror the backend DTOs.
- **Errors:** field errors from a `400` response (`ProblemDetail.errors`) are shown under each input.

```bash
npm install
npm run dev     # http://localhost:5173, proxies /api to http://localhost:8080
npm test        # Vitest
npm run lint
npm run build
```

The backend must be running on port 8080 for `npm run dev`.
