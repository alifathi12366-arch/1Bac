package com.example.bac1

import androidx.core.content.FileProvider

// provider مخصص للمكتبة، عشان ما يتعارضش مع أي FileProvider موجود عندك
class LibraryFileProvider : FileProvider()
