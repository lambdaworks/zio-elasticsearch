const lightCodeTheme = require('prism-react-renderer').themes.github;
const darkCodeTheme = require('prism-react-renderer').themes.dracula;

const description =
  'ZIO Elasticsearch is a type-safe, ZIO-native Elasticsearch client for Scala 2.12, 2.13 and 3, with streaming, bulk requests, aggregations and kNN search.';

const config = {
  title: 'ZIO Elasticsearch',
  tagline: 'Type-safe and streaming-friendly ZIO-native Elasticsearch client',
  url: 'https://lambdaworks.github.io',
  baseUrl: '/zio-elasticsearch/',
  onBrokenLinks: 'throw',
  onBrokenMarkdownLinks: 'warn',
  favicon: 'img/favicon.png',
  customFields: {
    description
  },
  organizationName: 'lambdaworks',
  projectName: 'zio-elasticsearch',
  i18n: {
    defaultLocale: 'en',
    locales: ['en']
  },
  presets: [
    [
      'classic',
      ({
        docs: {
          path: '../modules/docs/target/mdoc',
          routeBasePath: '/',
          sidebarPath: require.resolve('./sidebars.js'),
          editUrl:
            ({ docPath }) => `https://github.com/lambdaworks/zio-elasticsearch/edit/main/docs/${docPath}`
        },
        blog: false,
        theme: {
          customCss: require.resolve('./src/css/custom.css')
        }
      })
    ]
  ],
  themes: [
    [
      require.resolve('@easyops-cn/docusaurus-search-local'),
      {
        hashed: true,
        indexBlog: false,
        indexPages: false,
        docsRouteBasePath: '/',
        docsDir: '../modules/docs/target/mdoc',
        highlightSearchTermsOnTargetPage: true
      }
    ]
  ],
  themeConfig:
    ({
      image: 'img/favicon.png',
      metadata: [
        {
          name: 'description',
          content: description
        },
        {
          name: 'keywords',
          content:
            'scala, zio, elasticsearch, elasticsearch client, scala elasticsearch client, type-safe, functional programming, streaming'
        },
        {name: 'twitter:card', content: 'summary'}
      ],
      navbar: {
        title: 'ZIO Elasticsearch',
        logo: {
          alt: 'lambdaworks',
          src: 'img/logo.svg',
          srcDark: 'img/logo-dark.svg',
        },
        items: [
          {
            position: 'right',
            label: 'Overview',
            to: 'overview/'
          },
          {
            position: 'right',
            label: 'About',
            to: 'about/',
          },
          {
            href: 'https://javadoc.io/doc/io.lambdaworks/zio-elasticsearch_3',
            label: 'API',
            position: 'right'
          },
          {
            href: 'https://github.com/lambdaworks/zio-elasticsearch',
            label: 'GitHub',
            position: 'right'
          },
          {
            type: 'search',
            position: 'right'
          }
        ]
      },
      footer: {
        style: 'dark',
        logo: {
          alt: 'lambdaworks',
          src: 'img/logo-footer.svg',
          href: 'https://www.lambdaworks.io/'
        },
        links: [
          {  
            title: 'GitHub',
            items: [
              {
                html: `
                <a href="https://github.com/lambdaworks/zio-elasticsearch">
                  <img src="https://img.shields.io/github/stars/lambdaworks/zio-elasticsearch?style=social" alt="github" />
                </a>
              `
              }
            ]
          },
          {
            title: 'Additional resources',
            items: [
              {
                label: 'Scaladoc of ZIO Elasticsearch',
                to: 'pathname:///zio-elasticsearch/api/zio/elasticsearch'
              }
            ]
          }
        ],
        copyright: `Copyright © ${new Date().getFullYear()} LambdaWorks d.o.o.`
      },
      prism: {
        theme: lightCodeTheme,
        darkTheme: darkCodeTheme,
	additionalLanguages: ['java', 'scala']
      }
    })
};

module.exports = config;
