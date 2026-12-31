'use strict';

// Use this server's contract only. The browser owns the HTTP-only session cookie.
window.onload = () => {
  window.ui = SwaggerUIBundle({
    url: '/v3/api-docs',
    dom_id: '#swagger-ui',
    validatorUrl: null,
    queryConfigEnabled: false,
    persistAuthorization: false,
    deepLinking: true,
    filter: true,
    displayRequestDuration: true,
    docExpansion: 'list',
    defaultModelsExpandDepth: -1,
    requestInterceptor: async request => {
      const url = new URL(request.url, window.location.origin);
      if (url.origin !== window.location.origin) throw new Error('Dozvoljen je samo lokalni CMS.');
      request.credentials = 'same-origin';
      if (url.pathname.startsWith('/api/v1/') && !['GET', 'HEAD', 'OPTIONS'].includes(request.method.toUpperCase())) {
        // Login and logout rotate the token. Never persist it in browser storage.
        const response = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin', cache: 'no-store' });
        if (!response.ok) throw new Error('CSRF token nije dostupan.');
        const {header, token} = await response.json();
        if (header !== 'X-CSRF-TOKEN' || !token) throw new Error('Neispravan CSRF odgovor.');
        request.headers[header] = token;
      }
      return request;
    }
  });
};
